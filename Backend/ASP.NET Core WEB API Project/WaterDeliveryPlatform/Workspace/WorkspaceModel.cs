using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Stores;
using WaterDeliveryPlatform.Accounts;
using System.Text.Json;

namespace WaterDeliveryPlatform.Workspace;

public sealed class StockMovement
{
    public Guid Id { get; init; }
    public Guid StoreId { get; init; }
    public Guid ProductId { get; init; }
    public Guid ActorId { get; init; }
    public int FullDelta { get; init; }
    public int EmptyDelta { get; init; }
    public int Threshold { get; init; }
    public DateTimeOffset CreatedAtUtc { get; init; } = DateTimeOffset.UtcNow;
}

public sealed class SupportTicket
{
    public long Id { get; init; }
    public Guid StoreId { get; init; }
    public Guid ActorId { get; init; }
    public required string Subject { get; init; }
    public required string Priority { get; init; }
    public string Status { get; set; } = "Open";
    public DateTimeOffset CreatedAtUtc { get; init; } = DateTimeOffset.UtcNow;
}

public sealed class StaffInvite
{
    public Guid Id { get; init; } = Guid.NewGuid();
    public Guid StoreId { get; init; }
    public required string Email { get; init; }
    public required string Role { get; init; }
    public required string TokenHash { get; init; }
    public DateTimeOffset ExpiresAtUtc { get; init; }
    public bool Used { get; set; }
}

internal static class WorkspaceModel
{
    internal static void ConfigureWorkspace(this ModelBuilder model)
    {
        var stock = model.Entity<StockMovement>();
        stock.ToTable("stock_movements", t => t.HasCheckConstraint("ck_stock_threshold", "threshold >= 0"));
        stock.HasOne<StoreProduct>().WithMany().HasForeignKey(x => new { x.StoreId, x.ProductId })
            .OnDelete(DeleteBehavior.Restrict);
        stock.HasOne<UserAccount>().WithMany().HasForeignKey(x => x.ActorId).OnDelete(DeleteBehavior.Restrict);
        var ticket = model.Entity<SupportTicket>();
        ticket.ToTable("support_tickets");
        ticket.HasOne<Store>().WithMany().HasForeignKey(x => x.StoreId);
        ticket.HasOne<UserAccount>().WithMany().HasForeignKey(x => x.ActorId).OnDelete(DeleteBehavior.Restrict);
        var invite = model.Entity<StaffInvite>();
        invite.ToTable("staff_invites", t => t.HasCheckConstraint("ck_invite_role","role IN ('courier','operator')"));
        invite.HasOne<Store>().WithMany().HasForeignKey(x => x.StoreId);
        invite.HasIndex(x => x.TokenHash).IsUnique();
        invite.Property(x => x.Used).IsConcurrencyToken();
        foreach (var type in new[] { typeof(StockMovement), typeof(SupportTicket), typeof(StaffInvite) })
            foreach (var property in model.Entity(type).Metadata.GetProperties())
                property.SetColumnName(JsonNamingPolicy.SnakeCaseLower.ConvertName(property.Name));
    }
}
