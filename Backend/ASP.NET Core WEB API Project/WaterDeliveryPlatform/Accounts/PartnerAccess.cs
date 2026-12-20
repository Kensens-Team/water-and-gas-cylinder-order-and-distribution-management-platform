using System.Security.Claims;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Data;

namespace WaterDeliveryPlatform.Accounts;

public sealed class PartnerCredential
{
    public Guid UserId { get; init; }
    public required string Email { get; init; }
    public required string PasswordHash { get; set; }
    public bool IsActive { get; set; }
}

public sealed class PartnerSession
{
    public required string TokenHash { get; init; }
    public Guid UserId { get; init; }
    public DateTimeOffset ExpiresAtUtc { get; init; }
}

internal static class PartnerAccess
{
    internal const string Scheme = "PartnerSession";
    private static readonly PasswordHasher<PartnerCredential> Hasher = new();
    private static readonly string DummyHash = Hasher.HashPassword(null!, AccountAuthentication.NewToken());
    internal sealed record LoginRequest(string Email, string Password);

    internal static void MapPartnerAccess(this WebApplication app)
    {
        var group = app.MapGroup("/partner/auth");
        group.MapPost("/login", Login).RequireRateLimiting("partner-login");
        group.MapGet("/session", Session).RequireAuthorization(Scheme);
        group.MapDelete("/session", Logout).RequireAuthorization(Scheme);
    }

    private static async Task<IResult> Login(LoginRequest body, PlatformDbContext db, CancellationToken ct)
    {
        var email = body.Email?.Trim().ToLowerInvariant();
        if (string.IsNullOrEmpty(email) || email.Length > 254 || email.Contains('\0') ||
            string.IsNullOrEmpty(body.Password) || body.Password.Length > 256)
            return Results.BadRequest(new { error = "invalid_login" });

        var account = await db.PartnerCredentials.AsNoTracking()
            .SingleOrDefaultAsync(c => c.Email == email && c.IsActive &&
                db.Users.Any(u => u.Id == c.UserId && u.IsPartner), ct);
        var verified = Hasher.VerifyHashedPassword(account!, account?.PasswordHash ?? DummyHash, body.Password);
        if (account == null || verified == PasswordVerificationResult.Failed)
            return Results.Json(new { error = "invalid_credentials" }, statusCode: 401);

        var token = AccountAuthentication.NewToken();
        var now = DateTimeOffset.UtcNow;
        var expiresAtUtc = now.AddHours(12);
        await db.PartnerSessions.Where(s => s.UserId == account.UserId && s.ExpiresAtUtc <= now)
            .ExecuteDeleteAsync(ct);
        db.PartnerSessions.Add(new PartnerSession
        {
            UserId = account.UserId, TokenHash = AccountAuthentication.HashToken(token), ExpiresAtUtc = expiresAtUtc
        });
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { sessionToken = token, expiresAtUtc, account.Email });
    }

    private static async Task<IResult> Session(ClaimsPrincipal user, PlatformDbContext db, CancellationToken ct)
    {
        var hash = user.FindFirstValue(AccountAuthentication.SessionHashClaim);
        var session = await (from s in db.PartnerSessions
                             join c in db.PartnerCredentials on s.UserId equals c.UserId
                             where s.TokenHash == hash && c.IsActive && s.ExpiresAtUtc > DateTimeOffset.UtcNow
                             select new { s.ExpiresAtUtc, c.Email }).SingleOrDefaultAsync(ct);
        return session == null ? Results.Unauthorized() : Results.Ok(session);
    }

    private static async Task<IResult> Logout(ClaimsPrincipal user, PlatformDbContext db, CancellationToken ct)
    {
        var hash = user.FindFirstValue(AccountAuthentication.SessionHashClaim);
        await db.PartnerSessions.Where(s => s.TokenHash == hash).ExecuteDeleteAsync(ct);
        return Results.NoContent();
    }
}
