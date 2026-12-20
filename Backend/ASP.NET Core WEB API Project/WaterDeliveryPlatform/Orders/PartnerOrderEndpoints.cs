using System.Security.Claims;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Stores;

namespace WaterDeliveryPlatform.Orders;

internal static class PartnerOrderEndpoints
{
    internal static void MapPartnerOrderEndpoints(this WebApplication app)
    {
        var stores = app.MapGroup("/partner/stores").RequireAuthorization(PartnerAccess.Scheme);
        stores.MapGet("", Memberships);
        var branch = stores.MapGroup("/{storeId:guid}");
        branch.MapGet("/couriers", Couriers);
        branch.MapGet("/orders", List);
        var single = branch.MapGroup("/orders/{id:guid}");
        single.MapGet("", Detail);
        single.MapPost("/accept", (Guid storeId, Guid id, ClaimsPrincipal user, PlatformDbContext db,
            CancellationToken ct) => Change(storeId, id, user, db, Step.Accept, null, null, ct));
        single.MapPost("/assign", (Guid storeId, Guid id, AssignCourierRequest body, ClaimsPrincipal user,
            PlatformDbContext db, CancellationToken ct) =>
            Change(storeId, id, user, db, Step.Assign, body.CourierUserId, body.ExpectedAssignmentId, ct));
        single.MapPost("/dispatch", (Guid storeId, Guid id, DeliveryStepRequest body, ClaimsPrincipal user,
            PlatformDbContext db, CancellationToken ct) =>
            Change(storeId, id, user, db, Step.Dispatch, null, body.AssignmentId, ct));
        single.MapPost("/deliver", (Guid storeId, Guid id, DeliveryStepRequest body, ClaimsPrincipal user,
            PlatformDbContext db, CancellationToken ct) =>
            Change(storeId, id, user, db, Step.Deliver, null, body.AssignmentId, ct));
    }

    private enum Step { Accept, Assign, Dispatch, Deliver }

    private static Guid Actor(ClaimsPrincipal user) => Guid.Parse(user.FindFirstValue(ClaimTypes.NameIdentifier)!);
    private static IResult Denied() => Results.Json(new { error = "partner_forbidden" }, statusCode: 403);
    private static IResult Missing() => Results.NotFound(new { error = "order_not_found" });
    private static IResult DetailResult(Order order) => Results.Ok(new PartnerOrderDetail(
        OrderEndpoints.Dto(order), order.Source, order.CourierUserId, order.AssignmentId, order.GuestName, order.GuestPhone));

    private static async Task<IResult> Memberships(ClaimsPrincipal user, PlatformDbContext db, CancellationToken ct)
    {
        var actor = Actor(user);
        var items = await (from m in db.StoreStaff
                           join s in db.Stores on m.StoreId equals s.Id
                           where m.IsActive && m.UserId == actor
                           orderby s.Name, s.Id
                           select new PartnerStoreDto(s.Id, s.Name, m.Role)).ToArrayAsync(ct);
        return Results.Ok(new { items });
    }

    private static IQueryable<StoreStaff> Staff(PlatformDbContext db, Guid storeId) =>
        db.StoreStaff.Where(m => m.StoreId == storeId && m.IsActive);

    private static async Task<IResult> Couriers(Guid storeId, ClaimsPrincipal user,
        PlatformDbContext db, CancellationToken ct)
    {
        var actor = Actor(user);
        var staff = Staff(db, storeId);
        var allowed = staff.Where(m => m.UserId == actor && (m.Role == "manager" || m.Role == "operator"));
        if (!await allowed.AnyAsync(ct)) return Denied();
        var items = await (from m in staff
                           join u in db.Users on m.UserId equals u.Id
                           where m.Role == "courier" && allowed.Any()
                           orderby u.FirstName, u.LastName, m.UserId
                           select new CourierDto(m.UserId, m.DisplayTitle, u.FirstName, u.LastName)).ToArrayAsync(ct);
        return Results.Ok(new { items });
    }

    private static IQueryable<Order> Visible(PlatformDbContext db, Guid storeId, Guid actor) =>
        db.Orders.Where(o => o.StoreId == storeId && db.StoreStaff.Any(m =>
            m.StoreId == o.StoreId && m.IsActive && m.UserId == actor &&
            (m.Role == "manager" || m.Role == "operator" ||
             (m.Role == "courier" && o.CourierUserId == actor))));

    private static IQueryable<Order> WithDetails(IQueryable<Order> orders) =>
        orders.Include(o => o.Items).Include(o => o.History).Include(o => o.Payment)
            .Include(o => o.Address).AsSingleQuery();

    private static async Task<IResult> List(Guid storeId, long? before, int? limit, string? status,
        ClaimsPrincipal user, PlatformDbContext db, CancellationToken ct)
    {
        var actor = Actor(user);
        if (!await Staff(db, storeId).AnyAsync(m => m.UserId == actor, ct)) return Denied();
        var size = limit ?? 20;
        if (size is < 1 or > 50 || before is <= 0) return Results.BadRequest(new { error = "invalid_page" });
        var query = Visible(db, storeId, actor);
        if (before.HasValue) query = query.Where(o => o.OrderNumber < before.Value);
        if (status != null) query = query.Where(o => o.Status == status);
        var rows = await query.OrderByDescending(o => o.OrderNumber).Take(size + 1)
            .Select(o => new PartnerOrderSummary(o.Id, o.OrderNumber, o.Status, o.Source, o.CreatedAtUtc,
                o.Total, "TRY", o.CourierUserId, o.AssignmentId, o.RoutePosition)).ToArrayAsync(ct);
        return Results.Ok(new PartnerOrderPage(rows.Take(size).ToArray(),
            rows.Length > size ? rows[size - 1].OrderNumber : null));
    }

    private static async Task<IResult> Detail(Guid storeId, Guid id, ClaimsPrincipal user,
        PlatformDbContext db, CancellationToken ct)
    {
        var order = await WithDetails(Visible(db, storeId, Actor(user)).AsNoTracking())
            .SingleOrDefaultAsync(o => o.Id == id, ct);
        return order == null ? Missing() : DetailResult(order);
    }

    // Keep active membership and role stable until the order and history commit.
    private static Task<StoreStaff?> LockMember(PlatformDbContext db, Guid storeId, Guid userId,
        CancellationToken ct) => db.StoreStaff.FromSqlInterpolated($"""
            SELECT * FROM store_staff
            WHERE store_id = {storeId} AND user_id = {userId} AND is_active
            FOR SHARE
            """).AsNoTracking().SingleOrDefaultAsync(ct);

    private static async Task<IResult> Change(Guid storeId, Guid id, ClaimsPrincipal user, PlatformDbContext db,
        Step step, Guid? courier, Guid? assignment, CancellationToken ct)
    {
        var actor = Actor(user);
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        var member = await LockMember(db, storeId, actor, ct);
        var delivery = step is Step.Dispatch or Step.Deliver;
        if (delivery ? member?.Role != "courier" : member?.Role is not ("manager" or "operator"))
            return Denied();

        var order = await WithDetails(Visible(db, storeId, actor)).SingleOrDefaultAsync(o => o.Id == id, ct);
        if (order == null) return Missing();
        if (step != Step.Accept && order.AssignmentId != assignment)
            return Results.Conflict(new { error = "assignment_changed" });

        switch (step)
        {
            case Step.Accept when order.Status == "pending":
                order.Status = "confirmed";
                break;
            case Step.Assign when order.Status is "confirmed" or "preparing":
                if (courier is not Guid target || target == Guid.Empty ||
                    (await LockMember(db, storeId, target, ct))?.Role != "courier")
                    return Results.BadRequest(new { error = "invalid_courier" });
                if (order.CourierUserId == target)
                    return Results.Conflict(new { error = "already_assigned" });
                order.CourierUserId = target;
                order.RoutePosition = null;
                order.AssignmentId = Guid.NewGuid();
                break;
            case Step.Dispatch when order.Status is "confirmed" or "preparing":
                order.Status = "outForDelivery";
                break;
            case Step.Deliver when order.Status == "outForDelivery":
                order.Status = "delivered";
                break;
            default:
                return Results.Conflict(new { error = "invalid_transition" });
        }

        if (step != Step.Assign)
            order.History.Add(new OrderStatusHistory { Status = order.Status });
        try
        {
            await db.SaveChangesAsync(ct);
            await tx.CommitAsync(ct);
            return DetailResult(order);
        }
        catch (DbUpdateConcurrencyException)
        {
            return Results.Conflict(new { error = "status_changed" });
        }
    }
}
