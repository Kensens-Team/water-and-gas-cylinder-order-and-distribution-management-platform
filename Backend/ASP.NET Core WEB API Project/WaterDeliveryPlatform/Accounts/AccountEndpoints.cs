using System.Security.Claims;
using System.Text.Json;
using System.Text.RegularExpressions;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Locations;

namespace WaterDeliveryPlatform.Accounts;

internal static partial class AccountEndpoints
{
    private static readonly TimeSpan ChallengeLifetime = TimeSpan.FromMinutes(5);
    private static readonly TimeSpan SendCooldown = TimeSpan.FromMinutes(1);
    private const int MaximumAttempts = 5;

    public static void MapAccountEndpoints(this WebApplication app)
    {
        var auth = app.MapGroup("/auth");
        auth.MapPost("/phone/start", StartAsync).RequireRateLimiting("phone-start");
        auth.MapPost("/phone/verify", VerifyAsync).RequireRateLimiting("phone-verify");
        auth.MapGet("/session", ReadSessionAsync).RequireAuthorization(AccountAuthentication.SchemeName);
        auth.MapDelete("/session", EndSessionAsync).RequireAuthorization(AccountAuthentication.SchemeName);
        auth.MapGet("/addresses", ListAddressesAsync).RequireAuthorization(AccountAuthentication.SchemeName);
        auth.MapPost("/addresses", SaveAddressAsync).RequireAuthorization(AccountAuthentication.SchemeName);
        app.MapGet("/locations/districts", (LocationCatalog locations) => Options(locations.Districts()))
            .RequireRateLimiting("location-search");
        app.MapGet("/locations/subdistricts", (string? districtId, LocationCatalog locations) =>
            Options(Guid.TryParse(districtId, out var id) ? locations.Subdistricts(id) : null))
            .RequireRateLimiting("location-search");
        app.MapGet("/locations/neighborhoods", (string? subdistrictId, LocationCatalog locations) =>
            Options(Guid.TryParse(subdistrictId, out var id) ? locations.Neighborhoods(id) : null))
            .RequireRateLimiting("location-search");
        app.MapGet("/locations/search", SearchLocationsAsync).RequireRateLimiting("location-search");
        app.MapGet("/locations/resolve", ResolveLocationAsync).RequireRateLimiting("location-resolve");
    }

    private static async Task<IResult> StartAsync(
        StartVerification input, PlatformDbContext db, IPhoneVerificationProvider provider,
        HttpContext context, CancellationToken cancellationToken)
    {
        if (input.PhoneNumber is not { Length: <= 16 } phoneNumber || !E164Pattern().IsMatch(phoneNumber))
        {
            return Results.BadRequest(new { error = "invalid_phone_number" });
        }

        if (!provider.IsEnabled)
        {
            return Unavailable();
        }

        var id = Guid.NewGuid();
        var now = DateTimeOffset.UtcNow;
        var expiresAt = now.Add(ChallengeLifetime);
        var nextSendAt = now.Add(SendCooldown);
        var reserved = await db.Database.ExecuteSqlInterpolatedAsync($"""
            INSERT INTO phone_verifications (phone_number, id, provider, expires_at_utc, next_send_at_utc, attempts)
            VALUES ({phoneNumber}, {id}, {provider.Name}, {expiresAt}, {nextSendAt}, 0)
            ON CONFLICT (phone_number) DO UPDATE SET
                id = EXCLUDED.id, provider = EXCLUDED.provider, provider_reference = NULL,
                expires_at_utc = EXCLUDED.expires_at_utc, next_send_at_utc = EXCLUDED.next_send_at_utc,
                attempts = 0, consumed_at_utc = NULL
            WHERE phone_verifications.next_send_at_utc <= {now}
            """, cancellationToken);
        if (reserved == 0)
        {
            context.Response.Headers.RetryAfter = "60";
            return Results.Json(new { error = "phone_send_cooldown" }, statusCode: 429);
        }

        string? reference;
        try
        {
            reference = await provider.SendAsync(phoneNumber, cancellationToken);
        }
        catch (Exception exception) when (IsProviderFailure(exception, cancellationToken))
        {
            return Unavailable();
        }

        if (string.IsNullOrWhiteSpace(reference))
        {
            return Unavailable();
        }

        await db.PhoneVerifications.Where(x => x.Id == id)
            .ExecuteUpdateAsync(update => update.SetProperty(x => x.ProviderReference, reference), cancellationToken);
        return Results.Accepted(value: new { challengeId = id, expiresAtUtc = expiresAt });
    }

    private static async Task<IResult> VerifyAsync(
        VerifyPhone input, PlatformDbContext db, IPhoneVerificationProvider provider,
        IConfiguration configuration, CancellationToken cancellationToken)
    {
        if (input.ChallengeId == Guid.Empty || input.Code is not { Length: 6 } code ||
            !code.All(char.IsAsciiDigit))
        {
            return Results.BadRequest(new { error = "invalid_verification_input" });
        }

        if (!provider.IsEnabled)
        {
            return Unavailable();
        }

        var now = DateTimeOffset.UtcNow;
        var pending = db.PhoneVerifications.Where(x => x.Id == input.ChallengeId &&
            x.Provider == provider.Name && x.ProviderReference != null &&
            x.ConsumedAtUtc == null && x.ExpiresAtUtc > now);
        var attempt = await pending.Where(x => x.Attempts < MaximumAttempts)
            .ExecuteUpdateAsync(update => update.SetProperty(x => x.Attempts, x => x.Attempts + 1), cancellationToken);
        if (attempt == 0)
        {
            return InvalidCode();
        }

        var challenge = await pending.AsNoTracking().SingleOrDefaultAsync(cancellationToken);
        if (challenge is null)
        {
            return InvalidCode();
        }

        try
        {
            if (!await provider.VerifyAsync(challenge.ProviderReference!, code, cancellationToken))
            {
                return InvalidCode();
            }
        }
        catch (Exception exception) when (IsProviderFailure(exception, cancellationToken))
        {
            return Unavailable();
        }

        now = DateTimeOffset.UtcNow;
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        var consumed = await pending.ExecuteUpdateAsync(
            update => update.SetProperty(x => x.ConsumedAtUtc, now), cancellationToken);
        if (consumed == 0)
        {
            return InvalidCode();
        }

        await db.Database.ExecuteSqlInterpolatedAsync($"""
            INSERT INTO users (id, phone_number, phone_verified_at_utc, created_at_utc)
            VALUES ({Guid.NewGuid()}, {challenge.PhoneNumber}, {now}, {now})
            ON CONFLICT (phone_number) DO UPDATE SET phone_verified_at_utc = EXCLUDED.phone_verified_at_utc
            """, cancellationToken);
        var user = await db.Users.AsNoTracking()
            .SingleAsync(x => x.PhoneNumber == challenge.PhoneNumber, cancellationToken);

        var token = AccountAuthentication.NewToken();
        var days = configuration.GetValue("Sessions:LifetimeDays", 30);
        var expiresAt = now.AddDays(Math.Clamp(days, 1, 90));
        db.AccountSessions.Add(new AccountSession
        {
            TokenHash = AccountAuthentication.HashToken(token),
            UserId = user.Id,
            ExpiresAtUtc = expiresAt
        });
        await db.SaveChangesAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
        var hasDeliveryAddress = await db.DeliveryAddresses.AnyAsync(x => x.UserId == user.Id, cancellationToken);
        return Results.Ok(new
        {
            sessionToken = token,
            expiresAtUtc = expiresAt,
            nextStep = hasDeliveryAddress ? "home" : "deliveryAddress",
            user = Profile(user)
        });
    }

    private static async Task<IResult> ReadSessionAsync(
        ClaimsPrincipal principal, PlatformDbContext db, CancellationToken cancellationToken)
    {
        var hash = principal.FindFirstValue(AccountAuthentication.SessionHashClaim);
        var session = await db.AccountSessions.AsNoTracking().Include(x => x.User)
            .SingleOrDefaultAsync(x => x.TokenHash == hash && x.ExpiresAtUtc > DateTimeOffset.UtcNow, cancellationToken);
        if (session is null)
        {
            return Results.Unauthorized();
        }

        var addresses = await db.DeliveryAddresses.AsNoTracking()
            .Where(x => x.UserId == session.UserId)
            .OrderBy(x => x.CreatedAtUtc)
            .ToListAsync(cancellationToken);
        return Results.Ok(new
        {
            expiresAtUtc = session.ExpiresAtUtc,
            nextStep = addresses.Count == 0 ? "deliveryAddress" : "home",
            user = Profile(session.User),
            addresses
        });
    }

    private static async Task<IResult> EndSessionAsync(
        ClaimsPrincipal principal, PlatformDbContext db, CancellationToken cancellationToken)
    {
        var hash = principal.FindFirstValue(AccountAuthentication.SessionHashClaim);
        await db.AccountSessions.Where(x => x.TokenHash == hash).ExecuteDeleteAsync(cancellationToken);
        return Results.NoContent();
    }

    private static async Task<IResult> ListAddressesAsync(
        ClaimsPrincipal principal, PlatformDbContext db, CancellationToken cancellationToken)
    {
        var userId = UserId(principal);
        var addresses = await db.DeliveryAddresses.AsNoTracking()
            .Where(x => x.UserId == userId)
            .OrderBy(x => x.CreatedAtUtc)
            .ToListAsync(cancellationToken);
        return Results.Ok(new { items = addresses });
    }

    private static async Task<IResult> SaveAddressAsync(
        SaveDeliveryAddress input, ClaimsPrincipal principal, PlatformDbContext db, LocationCatalog locations,
        CancellationToken cancellationToken)
    {
        var name = input.Name?.Trim();
        var streetAddress = input.StreetAddress?.Trim();
        if (string.IsNullOrWhiteSpace(name) || name.Length > 80 ||
            string.IsNullOrWhiteSpace(streetAddress) || streetAddress.Length > 300 ||
            !double.IsFinite(input.Latitude) || input.Latitude is < -90 or > 90 ||
            !double.IsFinite(input.Longitude) || input.Longitude is < -180 or > 180 ||
            input.UserId.ValueKind != JsonValueKind.Undefined ||
            (input.AddressDetails is not null && input.AddressDetails.EnumerateRunes().Count() > 500) ||
            !OptionalAddressPartIsValid(input.BuildingNumber, 30) ||
            !OptionalAddressPartIsValid(input.Floor, 30) ||
            !OptionalAddressPartIsValid(input.Apartment, 30))
        {
            return Results.BadRequest(new { error = "invalid_delivery_address" });
        }

        if (!Guid.TryParse(input.DistrictId, out var districtId) ||
            !TryOptionalId(input.SubdistrictId, out var subdistrictId) ||
            !TryOptionalId(input.NeighborhoodId, out var neighborhoodId))
            return Results.BadRequest(new { error = LocationCatalog.InvalidHierarchy });
        if (!locations.TryGetAddressLocality(districtId, subdistrictId, neighborhoodId,
                input.Latitude, input.Longitude, out var locality, out var error))
            return Results.BadRequest(new { error });

        var address = new DeliveryAddress
        {
            UserId = UserId(principal),
            Name = name,
            StreetAddress = streetAddress,
            AddressDetails = input.AddressDetails?.Trim(),
            DistrictId = locality.District.Id,
            DistrictName = locality.District.Name,
            SubdistrictId = locality.Subdistrict?.Id,
            SubdistrictName = locality.Subdistrict?.Name,
            NeighborhoodId = locality.Neighborhood?.Id,
            NeighborhoodName = locality.Neighborhood?.Name,
            BuildingNumber = input.BuildingNumber?.Trim(),
            Floor = input.Floor?.Trim(),
            Apartment = input.Apartment?.Trim(),
            Latitude = input.Latitude,
            Longitude = input.Longitude
        };
        db.DeliveryAddresses.Add(address);
        await db.SaveChangesAsync(cancellationToken);
        return Results.Created($"/auth/addresses/{address.Id}", address);
    }

    private static IResult Options(LocationCatalog.Option[]? items) =>
        items is null ? Results.BadRequest(new { error = LocationCatalog.InvalidHierarchy }) : Results.Ok(new { items });

    private static IResult SearchLocationsAsync(string? q, Guid? districtId, int? limit, LocationCatalog locations)
    {
        if (q is { Length: > 100 } || (limit is not null and (< 1 or > 30)))
        {
            return Results.BadRequest(new { error = "invalid_location_search" });
        }

        return Results.Ok(locations.Search(q ?? string.Empty, districtId, limit ?? 20));
    }

    private static IResult ResolveLocationAsync(double latitude, double longitude, LocationCatalog locations)
    {
        if (!double.IsFinite(latitude) || latitude is < -90 or > 90 ||
            !double.IsFinite(longitude) || longitude is < -180 or > 180)
        {
            return Results.BadRequest(new { error = "invalid_coordinates" });
        }

        var resolved = locations.Resolve(latitude, longitude);
        return resolved is null ? Results.NotFound(new { error = "location_not_covered" }) : Results.Ok(resolved);
    }

    private static bool TryOptionalId(string? value, out Guid? id)
    {
        id = Guid.TryParse(value, out var parsed) ? parsed : null;
        return value is null || id.HasValue;
    }

    private static bool OptionalAddressPartIsValid(string? value, int maximumLength) =>
        value is null || value.Trim().Length <= maximumLength;

    private static Guid UserId(ClaimsPrincipal principal) =>
        Guid.Parse(principal.FindFirstValue(ClaimTypes.NameIdentifier)!);

    private static object Profile(UserAccount user) =>
        new { user.Id, user.PhoneNumber, user.FirstName, user.LastName, user.Email };

    private static bool IsProviderFailure(Exception exception, CancellationToken cancellationToken) =>
        exception is HttpRequestException or JsonException ||
        exception is OperationCanceledException && !cancellationToken.IsCancellationRequested;

    private static IResult Unavailable() =>
        Results.Json(new { error = "phone_verification_unavailable" }, statusCode: 503);

    private static IResult InvalidCode() =>
        Results.Json(new { error = "invalid_or_expired_code" }, statusCode: 401);

    [GeneratedRegex(@"\A\+[1-9][0-9]{1,14}\z")]
    private static partial Regex E164Pattern();

    private sealed record StartVerification(string? PhoneNumber);
    private sealed record VerifyPhone(Guid ChallengeId, string? Code);
    private sealed record SaveDeliveryAddress(string? Name, string? StreetAddress, double Latitude, double Longitude,
        string? DistrictId, string? SubdistrictId, string? NeighborhoodId, string? BuildingNumber, string? Floor, string? Apartment,
        string? AddressDetails)
    {
        // Reject even an explicit null. Only the authenticated principal supplies ownership.
        public JsonElement UserId { get; init; }
    }
}
