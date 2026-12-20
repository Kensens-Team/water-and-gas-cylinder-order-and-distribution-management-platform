using System.Security.Claims;
using System.Text.RegularExpressions;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Locations;
using WaterDeliveryPlatform.Orders;
using WaterDeliveryPlatform.Stores;

namespace WaterDeliveryPlatform.Workspace;

internal static class WorkspaceEndpoints
{
    internal static void MapWorkspace(this WebApplication app)
    {
        var group = app.MapGroup("/partner/stores/{storeId:guid}/workspace")
            .RequireAuthorization(PartnerAccess.Scheme);
        group.MapGet("", Read);
        group.MapPost("/{action}", Write);
        app.MapPost("/partner/auth/activate", Activate).RequireRateLimiting("partner-login");
    }

    private static readonly TimeZoneInfo Cyprus = TimeZoneInfo.FindSystemTimeZoneById("Europe/Nicosia");
    private static Guid Actor(ClaimsPrincipal user) => Guid.Parse(user.FindFirstValue(ClaimTypes.NameIdentifier)!);
    private static IResult Denied() => Results.Json(new { error = "partner_forbidden" }, statusCode: 403);
    private static IResult Invalid(string error = "invalid_request") => Results.BadRequest(new { error });
    private static bool Valid(string? s, int max) => !string.IsNullOrWhiteSpace(s) && s.Length <= max && !s.Contains('\0');
    private static bool Open(Store s, IEnumerable<StoreWorkingHours> hours)
    {
        var now = DateTimeOffset.UtcNow;
        var local = TimeZoneInfo.ConvertTime(now, Cyprus);
        var day = local.DayOfWeek == DayOfWeek.Sunday ? 7 : (int)local.DayOfWeek;
        var minute = local.Hour * 60 + local.Minute;
        return s.IsPublished && s.IsActive && !(s.PausedUntilUtc > now)
            && hours.Any(h => h.IsoWeekday == day && h.StartMinute <= minute && minute < h.EndMinute);
    }

    private static async Task<StoreStaff?> Member(PlatformDbContext db, Guid storeId, Guid actor, CancellationToken ct) =>
        await db.StoreStaff.FromSqlInterpolated($"""
            SELECT * FROM store_staff WHERE store_id={storeId} AND user_id={actor} AND is_active
            AND role IN ('manager','operator') FOR SHARE
            """).AsNoTracking().SingleOrDefaultAsync(ct);

    private static async Task<IResult> Read(Guid storeId, bool? includeImages, ClaimsPrincipal user, PlatformDbContext db,
        LocationCatalog catalog, CancellationToken ct)
    {
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        var me = await Member(db, storeId, Actor(user), ct);
        if (me == null) return Denied();
        var manager = me.Role == "manager";
        var s = await db.Stores.AsNoTracking().SingleAsync(x => x.Id == storeId, ct);
        var hours = await db.StoreWorkingHours.Where(x => x.StoreId == storeId)
            .OrderBy(x => x.IsoWeekday).ThenBy(x => x.StartMinute).ToArrayAsync(ct);
        var areas = await db.StoreServiceAreas.Where(x => x.StoreId == storeId && x.IsActive)
            .Select(x => x.LocationId).ToArrayAsync(ct);
        var orders = await (from o in db.Orders.AsNoTracking()
            join u in db.Users on o.UserId equals u.Id into accounts
            from customer in accounts.DefaultIfEmpty()
            where o.StoreId == storeId
            orderby o.OrderNumber descending
            select new
            {
                o.Id, o.OrderNumber, o.Source, o.Status, o.CreatedAtUtc, o.Total, o.CourierUserId,
                o.AssignmentId, o.RoutePosition, o.Payment.Method, PaymentStatus = o.Payment.Status,
                Customer = o.GuestName ?? ((customer.FirstName ?? "") + " " + (customer.LastName ?? "")),
                CustomerId = o.UserId, GuestKey = o.GuestPhone,
                Area = o.Address.NeighborhoodName ?? o.Address.SubdistrictName ?? o.Address.DistrictName ?? o.Address.Name,
                Items = o.Items.Select(i => new { i.ProductName, i.Quantity }).ToArray()
            }).ToArrayAsync(ct);
        var products = await (from offer in db.StoreProducts
            join p in db.Products on offer.ProductId equals p.Id
            where offer.StoreId == storeId orderby p.Name
            select new { p.Id, p.Name, p.Brand, p.Category, p.PackCount, p.UnitVolumeMl, offer.PriceTry, offer.IsForSale,
                ImagePng = includeImages == true ? p.ImagePng : null })
            .ToArrayAsync(ct);
        var stock = await db.Set<StockMovement>().Where(x => x.StoreId == storeId)
            .GroupBy(x => x.ProductId).Select(g => new { Id = g.Key, Full = g.Sum(x => x.FullDelta),
                Empty = g.Sum(x => x.EmptyDelta), Threshold = g.OrderByDescending(x => x.CreatedAtUtc)
                    .Select(x => x.Threshold).First() }).ToDictionaryAsync(x => x.Id, ct);
        var staff = await (from m in db.StoreStaff join u in db.Users on m.UserId equals u.Id
            where m.StoreId == storeId && (manager || (m.Role == "courier" && m.IsActive))
            select new { m.UserId, m.Role, m.IsActive, m.DisplayTitle, u.FirstName, u.LastName,
                Email = manager ? db.PartnerCredentials.Where(c => c.UserId == m.UserId)
                    .Select(c => c.Email).FirstOrDefault() : null }).ToArrayAsync(ct);
        var invites = await db.Set<StaffInvite>().Where(i => manager && i.StoreId == storeId && !i.Used
            && i.ExpiresAtUtc > DateTimeOffset.UtcNow).Select(i => new { i.Email, i.Role }).ToArrayAsync(ct);
        var tickets = await db.Set<SupportTicket>().Where(t => t.StoreId == storeId)
            .OrderByDescending(t => t.Id).Select(t => new { t.Id, t.Subject, t.Priority, t.Status }).ToArrayAsync(ct);
        var guestGroups = new Dictionary<string, int>();
        string CustomerKey(Guid? id, string? phone)
        {
            if (id.HasValue) return id.Value.ToString();
            guestGroups.TryAdd(phone!, guestGroups.Count + 1);
            return "phone-" + guestGroups[phone!];
        }
        return Results.Ok(new
        {
            s.Name, s.PhoneNumber, s.PausedUntilUtc, IsOpen = Open(s, hours), Hours = hours,
            Locations = manager ? catalog.Districts().SelectMany(d =>
                new[] { d }.Concat((catalog.Subdistricts(d.Id) ?? []).SelectMany(r =>
                    new[] { r }.Concat(catalog.Neighborhoods(r.Id) ?? [])))).ToArray() : [],
            Areas = areas.Where(catalog.IsActiveLocation).Select(id => new { id, name = catalog.ActiveName(id) }),
            Staff = staff, Invites = invites, Tickets = tickets,
            Products = products.Select(p => new { p.Id, p.Name, p.Brand, p.Category, p.PackCount, p.UnitVolumeMl,
                p.PriceTry, p.IsForSale, p.ImagePng, Stock = stock.GetValueOrDefault(p.Id) }),
            Orders = orders.Select(o => new { o.Id, o.OrderNumber, o.Source, o.Status, o.CreatedAtUtc, o.Total,
                o.CourierUserId, o.AssignmentId, o.RoutePosition, o.Method, o.PaymentStatus,
                Customer = o.Customer.Trim(), CustomerKey = CustomerKey(o.CustomerId, o.GuestKey), o.Area, o.Items })
        });
    }

    internal sealed record Command(Guid? ProductId, string? Name, string? Brand, decimal Price,
        int Volume, int Pack, bool Active, int Full, int Empty, int Threshold, string? Phone,
        string? Address, string? Note, Guid? Area, int Quantity, Guid RequestId, string? Email,
        string? Role, string? Priority, Guid[]? Orders, Guid? Courier, int Minutes, long TicketId,
        StoreWorkingHours[]? Hours, Guid[]? Areas);

    private static async Task<IResult> Write(Guid storeId, string action, Command body, ClaimsPrincipal user,
        PlatformDbContext db, LocationCatalog catalog, CancellationToken ct)
    {
        var actor = Actor(user);
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        var m = await Member(db, storeId, actor, ct);
        if (m == null || (m.Role != "manager" && action is not ("manual" or "ticket" or "route"))) return Denied();
        var store = await db.Stores.FromSqlInterpolated($"SELECT * FROM stores WHERE id={storeId} FOR UPDATE")
            .SingleAsync(ct);
        var offers = db.StoreProducts.Where(x => x.StoreId == storeId);
        object result = new { ok = true };
        switch (action)
        {
            case "manual":
            {
                if (!Valid(body.Name, 100) || !Valid(body.Phone, 16) || !Regex.IsMatch(body.Phone!, @"^\+[1-9][0-9]{6,14}$")
                    || !Valid(body.Address, 300) || body.Quantity is < 1 or > 999 || body.RequestId == Guid.Empty
                    || body.Note?.Length > 500 || body.Note?.Contains('\0') == true) return Invalid();
                var hash = Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(
                    System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(body)));
                var old = await db.Orders.SingleOrDefaultAsync(o => o.StoreId == storeId && o.Source == "phone"
                    && o.IdempotencyKey == body.RequestId, ct);
                if (old != null) return old.RequestHash == hash ? Results.Ok(new { old.Id })
                    : Results.Conflict(new { error = "idempotency_conflict" });
                if (!Open(store, await db.StoreWorkingHours.Where(x => x.StoreId == storeId).ToListAsync(ct)))
                    return Results.Conflict(new { error = "store_closed" });
                if (body.Area is not Guid area || !catalog.IsActiveLocation(area) ||
                    !await db.StoreServiceAreas.AnyAsync(x => x.StoreId == storeId && x.LocationId == area && x.IsActive, ct))
                    return Invalid("invalid_area");
                var offer = await offers.SingleOrDefaultAsync(x => x.ProductId == body.ProductId && x.IsForSale && x.Category == "water", ct);
                if (offer == null || offer.PriceTry != body.Price) return Results.Conflict(new { error = "quote_changed" });
                var p = await db.Products.SingleAsync(x => x.Id == offer.ProductId, ct);
                var order = new Order { UserId = null, StoreId = storeId, StoreName = store.Name, Source = "phone",
                    GuestName = body.Name, GuestPhone = body.Phone, CustomerNote = body.Note,
                    IdempotencyKey = body.RequestId, RequestHash = hash, Total = offer.PriceTry * body.Quantity,
                    Address = new OrderAddress { AddressId = Guid.NewGuid(), Name = catalog.ActiveName(area)!,
                        StreetAddress = body.Address!, AddressDetails = catalog.ActiveName(area) },
                    Items = [new OrderItem { ProductId = p.Id, ProductName = p.Name, Brand = p.Brand,
                        UnitPrice = offer.PriceTry, Quantity = body.Quantity }] };
                order.History.Add(new OrderStatusHistory { Status = order.Status, AtUtc = order.CreatedAtUtc });
                db.Orders.Add(order);
                result = new { order.Id };
                break;
            }
            case "product":
            {
                if (body.Price is <= 0 or >= 10000000000m || decimal.Round(body.Price, 2) != body.Price) return Invalid();
                if (body.ProductId is Guid id)
                {
                    var existing = await offers.SingleOrDefaultAsync(x => x.ProductId == id && x.Category == "water", ct);
                    if (existing == null) return Invalid();
                    existing.PriceTry = body.Price;
                    existing.IsForSale = body.Active;
                }
                else
                {
                    if (!Valid(body.Name, 160) || !Valid(body.Brand, 100) || body.Volume <= 0 || body.Pack <= 0) return Invalid();
                    var p = new Product { Name = body.Name!, Brand = body.Brand!, Category = "water",
                        PackCount = body.Pack, UnitVolumeMl = body.Volume };
                    db.Add(p);
                    db.Add(new StoreProduct { StoreId = storeId, ProductId = p.Id, Category = "water",
                        IsForSale = body.Active, PriceTry = body.Price });
                }
                break;
            }
            case "stock":
            {
                if (body.ProductId is not Guid id || body.RequestId == Guid.Empty || body.Threshold < 0 ||
                    !await offers.AnyAsync(x => x.ProductId == id, ct)) return Invalid();
                var movements = db.Set<StockMovement>().Where(x => x.StoreId == storeId && x.ProductId == id);
                if (await db.Set<StockMovement>().AnyAsync(x => x.Id == body.RequestId, ct))
                    return Results.Conflict(new { error = "already_recorded" });
                var full = await movements.SumAsync(x => (long)x.FullDelta, ct) + body.Full;
                var empty = await movements.SumAsync(x => (long)x.EmptyDelta, ct) + body.Empty;
                if (full is < 0 or > int.MaxValue || empty is < 0 or > int.MaxValue) return Invalid("invalid_balance");
                db.Add(new StockMovement { Id = body.RequestId, ActorId = actor, StoreId = storeId,
                    ProductId = id, FullDelta = body.Full, EmptyDelta = body.Empty, Threshold = body.Threshold });
                break;
            }
            case "ticket":
                if (!Valid(body.Name, 250) || body.Priority is not ("Normal" or "High")) return Invalid();
                db.Add(new SupportTicket { StoreId = storeId, ActorId = actor, Subject = body.Name!, Priority = body.Priority });
                break;
            case "close":
                var ticket = await db.Set<SupportTicket>().SingleOrDefaultAsync(t => t.Id == body.TicketId && t.StoreId == storeId, ct);
                if (ticket == null) return Invalid();
                ticket.Status = "Closed";
                break;
            case "pause":
                if (body.Minutes is < 0 or > 1440) return Invalid();
                store.PausedUntilUtc = body.Minutes == 0 ? null : DateTimeOffset.UtcNow.AddMinutes(body.Minutes);
                break;
            case "settings":
                if (!Valid(body.Name, 160) || !Valid(body.Phone, 16) ||
                    !Regex.IsMatch(body.Phone!, @"^\+[1-9][0-9]{6,14}$")) return Invalid();
                if (body.Areas != null)
                {
                    if (body.Areas.Length == 0 || body.Areas.Any(id => !catalog.IsActiveLocation(id))) return Invalid("invalid_area");
                    var entries = await db.StoreServiceAreas.Where(a => a.StoreId == storeId).ToListAsync(ct);
                    foreach (var a in entries) a.IsActive = body.Areas.Contains(a.LocationId);
                    foreach (var id in body.Areas.Except(entries.Select(a => a.LocationId)))
                        db.Add(new StoreServiceArea { StoreId = storeId, LocationId = id });
                }
                if (body.Hours != null)
                {
                    foreach (var day in body.Hours.GroupBy(h => h.IsoWeekday))
                    {
                        var last = 0;
                        foreach (var h in day.OrderBy(h => h.StartMinute))
                        {
                            if (day.Key is < 1 or > 7 || h.StartMinute < last || h.StartMinute >= h.EndMinute ||
                                h.EndMinute > 1440) return Invalid("invalid_hours");
                            last = h.EndMinute;
                        }
                    }
                    await db.StoreWorkingHours.Where(x => x.StoreId == storeId).ExecuteDeleteAsync(ct);
                    foreach (var h in body.Hours)
                        db.Add(new StoreWorkingHours { StoreId = storeId, IsoWeekday = h.IsoWeekday,
                            StartMinute = h.StartMinute, EndMinute = h.EndMinute });
                }
                store.Name = body.Name!;
                store.PhoneNumber = body.Phone!;
                break;
            case "route":
            {
                if (body.Courier is not Guid driver || body.Orders is not {Length: > 0 and <= 200} ids ||
                    !await db.StoreStaff.AnyAsync(x => x.StoreId == storeId && x.UserId == driver &&
                        x.IsActive && x.Role == "courier", ct)) return Invalid();
                var orders = await db.Orders.Where(o => o.StoreId == storeId && o.CourierUserId == driver &&
                    (o.Status == "confirmed" || o.Status == "preparing" || o.Status == "outForDelivery")).ToListAsync(ct);
                if (orders.Count != ids.Length || orders.Any(x => !ids.Contains(x.Id)))
                    return Results.Conflict(new { error = "assignment_changed" });
                foreach (var o in orders) o.RoutePosition = Array.IndexOf(ids, o.Id) + 1;
                break;
            }
            case "invite":
            {
                var email = body.Email?.Trim().ToLowerInvariant();
                if (!Valid(email, 254) || !System.Net.Mail.MailAddress.TryCreate(email, out var mail)
                    || mail.Address != email || body.Role is not ("courier" or "operator")) return Invalid();
                if (await db.PartnerCredentials.AnyAsync(x => x.Email == email, ct))
                    return Results.Conflict(new { error = "account_exists" });
                var token = AccountAuthentication.NewToken();
                await db.Set<StaffInvite>().Where(i => i.StoreId == storeId && i.Email == email && !i.Used)
                    .ExecuteUpdateAsync(q => q.SetProperty(i => i.Used, true), ct);
                db.Add(new StaffInvite { StoreId = storeId, Email = email, Role = body.Role,
                    TokenHash = AccountAuthentication.HashToken(token), ExpiresAtUtc = DateTimeOffset.UtcNow.AddHours(24) });
                result = new { token };
                break;
            }
            default: return Invalid();
        }
        try { await db.SaveChangesAsync(ct); await tx.CommitAsync(ct); }
        catch (DbUpdateConcurrencyException) { return Results.Conflict(new { error = "status_changed" }); }
        return Results.Ok(result);
    }

    internal sealed record Activation(string Token, string Name, string Password);
    private static async Task<IResult> Activate(Activation body, PlatformDbContext db, CancellationToken ct)
    {
        if (!Valid(body.Name, 100) || body.Password is not {Length: >= 12 and <= 256} ||
            body.Token is not {Length: 43} || !Regex.IsMatch(body.Token, "^[a-zA-Z0-9_-]+$")) return Invalid();
        var hash = AccountAuthentication.HashToken(body.Token);
        var invite = await db.Set<StaffInvite>().SingleOrDefaultAsync(x => x.TokenHash == hash && !x.Used &&
            x.ExpiresAtUtc > DateTimeOffset.UtcNow, ct);
        if (invite == null) return Invalid("invalid_invite");
        var user = new UserAccount { FirstName = body.Name, IsPartner = true };
        var credential = new PartnerCredential { UserId = user.Id, Email = invite.Email, PasswordHash = "", IsActive = true };
        credential.PasswordHash = new PasswordHasher<PartnerCredential>().HashPassword(credential, body.Password);
        invite.Used = true;
        db.AddRange(user, credential, new StoreStaff { StoreId = invite.StoreId, UserId = user.Id,
            Role = invite.Role, DisplayTitle = body.Name, IsActive = true });
        try { await db.SaveChangesAsync(ct); }
        catch (DbUpdateException e) when (e is DbUpdateConcurrencyException || e.InnerException is Npgsql.PostgresException { SqlState: "23505" })
        { return Invalid("invalid_invite"); }
        return Results.Ok(new { invite.Email });
    }
}
