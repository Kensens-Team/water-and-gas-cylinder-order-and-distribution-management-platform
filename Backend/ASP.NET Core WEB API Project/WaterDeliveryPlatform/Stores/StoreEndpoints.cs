using System.Security.Claims;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Locations;

namespace WaterDeliveryPlatform.Stores;

internal static class StoreEndpoints
{
    private static readonly TimeZoneInfo Nicosia = TimeZoneInfo.FindSystemTimeZoneById("Europe/Nicosia");

    public static void MapStoreEndpoints(this WebApplication app)
    {
        var stores = app.MapGroup("/stores").RequireAuthorization(AccountAuthentication.SchemeName);
        stores.MapGet("", ListAsync);
        stores.MapGet("/{id:guid}/products", ProductsAsync);
    }

    private static async Task<IResult> ListAsync(string? addressId, ClaimsPrincipal principal,
        PlatformDbContext db, LocationCatalog locations, CancellationToken cancellationToken)
    {
        if (!Guid.TryParse(addressId, out var selectedId))
            return Results.BadRequest(new { error = "invalid_address_id" });

        var stores = await EligibleStoresAsync(selectedId, principal, db, locations, cancellationToken);
        if (stores is null)
            return Results.NotFound(new { error = "address_not_found" });

        var items = await stores.OrderBy(s => s.Name).ThenBy(s => s.Id).ToListAsync(cancellationToken);
        return Results.Ok(new { items });
    }

    private static async Task<IResult> ProductsAsync(Guid id, string? addressId, ClaimsPrincipal principal,
        PlatformDbContext db, LocationCatalog locations, CancellationToken cancellationToken)
    {
        if (!Guid.TryParse(addressId, out var selectedId))
            return Results.BadRequest(new { error = "invalid_address_id" });

        var stores = await EligibleStoresAsync(selectedId, principal, db, locations, cancellationToken);
        if (stores is null)
            return Results.NotFound(new { error = "address_not_found" });

        var result = await stores.Where(s => s.Id == id)
            .Select(s => new
            {
                store = s,
                items = (from offer in db.StoreProducts
                         join product in db.Products on offer.ProductId equals product.Id
                         where offer.StoreId == s.Id && offer.IsForSale && product.Category == "water"
                         orderby product.Brand, product.Name, product.Id
                         select new
                         {
                             product.Id, product.Name, product.Brand, product.Category, product.ImagePng,
                             product.UnitVolumeMl, product.PackCount, offer.PriceTry, currency = "TRY"
                         }).ToList()
            }).SingleOrDefaultAsync(cancellationToken);

        return result is null ? Results.NotFound(new { error = "store_not_found" }) : Results.Ok(result);
    }

    internal static async Task<IQueryable<StoreSummary>?> EligibleStoresAsync(Guid addressId,
        ClaimsPrincipal principal, PlatformDbContext db, LocationCatalog locations, CancellationToken cancellationToken)
    {
        var userId = Guid.Parse(principal.FindFirstValue(ClaimTypes.NameIdentifier)!);
        var address = await db.DeliveryAddresses
            .Where(a => a.Id == addressId && a.UserId == userId)
            .Select(a => new { a.Latitude, a.Longitude, a.DistrictId, a.SubdistrictId, a.NeighborhoodId })
            .SingleOrDefaultAsync(cancellationToken);
        if (address is null)
            return null;

        locations.TryGetAddressLocality(address.DistrictId, address.SubdistrictId, address.NeighborhoodId,
            address.Latitude, address.Longitude, out var locality, out _);
        Guid[] ids = locality is null ? [] : new[] { locality.District, locality.Subdistrict, locality.Neighborhood }
            .OfType<LocationCatalog.LocationResult>().Select(x => x.Id).ToArray();

        var now = DateTimeOffset.UtcNow;
        var local = TimeZoneInfo.ConvertTime(now, Nicosia);
        var weekday = local.DayOfWeek == DayOfWeek.Sunday ? 7 : (int)local.DayOfWeek;
        var minute = local.Hour * 60 + local.Minute;

        return db.Stores
            .Where(s => s.IsActive && s.IsPublished && db.StoreServiceAreas.Any(a =>
                a.StoreId == s.Id && a.IsActive && ids.Contains(a.LocationId)))
            .Select(s => new StoreSummary
            {
                Id = s.Id, Name = s.Name, Slug = s.Slug, LogoUrl = s.LogoUrl,
                IsOpen = (s.PausedUntilUtc == null || s.PausedUntilUtc <= now) &&
                db.StoreWorkingHours.Any(h => h.StoreId == s.Id && h.IsoWeekday == weekday &&
                    h.StartMinute <= minute && minute < h.EndMinute)
            });
    }

    internal sealed class StoreSummary
    {
        public Guid Id { get; init; }
        public required string Name { get; init; }
        public required string Slug { get; init; }
        public string? LogoUrl { get; init; }
        public bool IsOpen { get; init; }
        public string StatusLabel => IsOpen ? "Açık" : "Kapalı";
    }
}
