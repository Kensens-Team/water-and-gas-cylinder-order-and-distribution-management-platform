using System.Data;
using System.Security.Claims;
using System.Security.Cryptography;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Npgsql;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Locations;
using WaterDeliveryPlatform.Stores;

namespace WaterDeliveryPlatform.Orders;

internal static class OrderEndpoints
{
    internal static void MapOrderEndpoints(this WebApplication app)
    {
        var group = app.MapGroup("/orders").RequireAuthorization(AccountAuthentication.SchemeName);
        group.MapPost("/preview", (CreateOrderRequest body, HttpContext ctx, PlatformDbContext db,
            LocationCatalog locations, CancellationToken ct) => Checkout(body, null, ctx.User, db, locations, ct));
        group.MapPost("", Create);
        group.MapGet("", List);
        group.MapGet("/latest", async (ClaimsPrincipal user, PlatformDbContext db, CancellationToken ct) =>
            Result(await Mine(user, db).OrderByDescending(o => o.OrderNumber).FirstOrDefaultAsync(ct)));
        group.MapGet("/{id:guid}", async (Guid id, ClaimsPrincipal user, PlatformDbContext db, CancellationToken ct) =>
            Result(await Mine(user, db).SingleOrDefaultAsync(o => o.Id == id, ct)));
        group.MapPost("/{id:guid}/reorder", Reorder);
        group.MapPost("/{id:guid}/cancel", Cancel);
    }

    private static Guid Owner(ClaimsPrincipal user) => Guid.Parse(user.FindFirstValue(ClaimTypes.NameIdentifier)!);
    private static IQueryable<Order> Mine(ClaimsPrincipal user, PlatformDbContext db)
    {
        var owner = Owner(user);
        return db.Orders.AsNoTracking().Where(o => o.UserId == owner)
            .Include(o => o.Address).Include(o => o.Payment).Include(o => o.Items).Include(o => o.History)
            .AsSingleQuery();
    }

    private static OrderLineDto[] Lines(Order order) => order.Items.OrderBy(i => i.ProductId)
        .Select(i => new OrderLineDto(i.ProductId, i.ProductName, i.Brand, i.Quantity, i.UnitPrice, i.LineTotal)).ToArray();

    internal static OrderDto Dto(Order o) => new(o.Id, o.OrderNumber, o.StoreId, o.StoreName,
        o.Status, o.CreatedAtUtc, o.Payment.Method, o.Payment.Status, o.CustomerNote, Lines(o),
        o.Total, 0, o.Total, "TRY", o.Address,
        o.History.OrderBy(h => h.Id).Select(h => new StatusDto(h.Status, h.AtUtc)).ToArray());

    private static IResult Result(Order? order) => order == null
        ? Results.NotFound(new { error = "order_not_found" }) : Results.Ok(Dto(order));

    private static async Task<IResult> List(long? before, int? limit, ClaimsPrincipal user,
        PlatformDbContext db, CancellationToken ct)
    {
        var size = limit ?? 20;
        if (size is < 1 or > 50 || before is <= 0)
            return Results.BadRequest(new { error = "invalid_page" });
        var query = Mine(user, db);
        if (before.HasValue) query = query.Where(o => o.OrderNumber < before.Value);
        var rows = await query.OrderByDescending(o => o.OrderNumber).Take(size + 1).ToListAsync(ct);
        return Results.Ok(new OrderPage(rows.Take(size).Select(Dto).ToArray(),
            rows.Count > size ? rows[size - 1].OrderNumber : null));
    }

    private static async Task<IResult> Reorder(Guid id, ReorderRequest body, ClaimsPrincipal user,
        PlatformDbContext db, LocationCatalog locations, CancellationToken ct)
    {
        var old = await Mine(user, db).SingleOrDefaultAsync(o => o.Id == id, ct);
        if (old == null) return Result(null);
        var request = new CreateOrderRequest(old.StoreId, body.AddressId, old.Payment.Method,
            old.Items.Select(i => new OrderLineRequest(i.ProductId, i.Quantity)).ToArray());
        return await Checkout(request, null, user, db, locations, ct);
    }

    private static async Task<IResult> Cancel(Guid id, ClaimsPrincipal user, PlatformDbContext db, CancellationToken ct)
    {
        var order = await Mine(user, db).AsTracking().SingleOrDefaultAsync(o => o.Id == id, ct);
        if (order == null || order.Status == "cancelled") return Result(order);
        if (order.Status != "pending") return Results.Conflict(new { error = "cannot_cancel" });
        order.Status = "cancelled";
        order.History.Add(new OrderStatusHistory { Status = order.Status });
        try { await db.SaveChangesAsync(ct); }
        catch (DbUpdateConcurrencyException) { return Results.Conflict(new { error = "status_changed" }); }
        return Result(order);
    }

    private static string Hash(object value) =>
        Convert.ToHexString(SHA256.HashData(JsonSerializer.SerializeToUtf8Bytes(value)));

    private static IResult Retry(Order existing, CreateOrderRequest body) =>
        existing.RequestHash == Hash(body) ? Result(existing) : Results.Conflict(new { error = "idempotency_conflict" });

    private static async Task<IResult> Create(CreateOrderRequest body, HttpContext ctx, PlatformDbContext db,
        LocationCatalog locations, CancellationToken ct)
    {
        if (!Guid.TryParse(ctx.Request.Headers["Idempotency-Key"].ToString(), out var key) || key == Guid.Empty)
            return Results.BadRequest(new { error = "invalid_idempotency_key" });
        try { return await Checkout(body, key, ctx.User, db, locations, ct); }
        catch (DbUpdateException e) when (e.InnerException is PostgresException
            { SqlState: "23505", ConstraintName: "ux_orders_retry" })
        {
            // A concurrent request committed after our transaction took its snapshot.
            db.ChangeTracker.Clear();
            return Retry(await Mine(ctx.User, db).SingleAsync(o => o.IdempotencyKey == key, ct), body);
        }
    }

    private static async Task<IResult> Checkout(CreateOrderRequest body, Guid? key, ClaimsPrincipal user,
        PlatformDbContext db, LocationCatalog locations, CancellationToken ct)
    {
        await using var tx = await db.Database.BeginTransactionAsync(IsolationLevel.RepeatableRead, ct);
        if (key.HasValue)
        {
            var existing = await Mine(user, db).SingleOrDefaultAsync(o => o.IdempotencyKey == key.Value, ct);
            if (existing != null) return Retry(existing, body);
        }
        if (body.StoreId == Guid.Empty || body.AddressId == Guid.Empty || body.PaymentMethod != "cash" ||
            body.CustomerNote?.Length > 500 || body.CustomerNote?.Contains('\0') == true ||
            body.Items is not { Length: >= 1 and <= 50 } ||
            body.Items.Any(i => i == null || i.ProductId == Guid.Empty || i.Quantity is < 1 or > 999) ||
            body.Items.DistinctBy(i => i.ProductId).Count() != body.Items.Length)
            return Results.BadRequest(new { error = "invalid_order" });

        var stores = await StoreEndpoints.EligibleStoresAsync(body.AddressId, user, db, locations, ct);
        if (stores == null) return Results.NotFound(new { error = "address_not_found" });
        var store = await stores.SingleOrDefaultAsync(s => s.Id == body.StoreId, ct);
        if (store == null) return Results.NotFound(new { error = "store_not_found" });
        if (!store.IsOpen) return Results.Conflict(new { error = "store_closed" });

        var owner = Owner(user);
        var address = await db.DeliveryAddresses.AsNoTracking()
            .SingleAsync(a => a.Id == body.AddressId && a.UserId == owner, ct);
        var quantities = body.Items.ToDictionary(i => i.ProductId, i => i.Quantity);
        var ids = quantities.Keys.ToArray();
        var offers = await (from offer in db.StoreProducts
                            join p in db.Products on offer.ProductId equals p.Id
                            where offer.StoreId == body.StoreId && offer.IsForSale &&
                                  p.Category == "water" && ids.Contains(p.Id)
                            select new { p.Id, p.Name, p.Brand, offer.PriceTry }).ToListAsync(ct);
        if (offers.Count != ids.Length) return Results.Conflict(new { error = "product_unavailable" });
        var items = offers.Select(p => new OrderItem
        {
            ProductId = p.Id, ProductName = p.Name, Brand = p.Brand,
            Quantity = quantities[p.Id], UnitPrice = p.PriceTry
        }).ToList();
        var order = new Order
        {
            UserId = owner, StoreId = store.Id, StoreName = store.Name, Address = OrderAddress.From(address),
            Items = items, CustomerNote = body.CustomerNote, Total = items.Sum(i => i.LineTotal),
            IdempotencyKey = key.GetValueOrDefault(), RequestHash = Hash(body)
        };
        var lines = Lines(order);
        var quote = Hash(new { owner, store.Id, store.Name, order.Address, lines });
        if (!key.HasValue)
            return Results.Ok(new OrderPreviewDto(store.Id, store.Name, address.Id, body.PaymentMethod,
                order.CustomerNote, lines, order.Total, 0, order.Total, "TRY", quote));
        if (body.QuoteId != null && body.QuoteId != quote)
            return Results.Conflict(new { error = "quote_changed" });

        order.History.Add(new OrderStatusHistory { Status = order.Status, AtUtc = order.CreatedAtUtc });
        db.Orders.Add(order);
        await db.SaveChangesAsync(ct);
        await tx.CommitAsync(ct);
        return Results.Created($"/orders/{order.Id}", Dto(order));
    }
}
