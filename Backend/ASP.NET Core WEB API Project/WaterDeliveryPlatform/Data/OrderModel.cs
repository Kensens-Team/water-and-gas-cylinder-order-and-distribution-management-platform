using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Orders;
using WaterDeliveryPlatform.Stores;
using System.Text.Json;

namespace WaterDeliveryPlatform.Data;

internal static class OrderModel
{
    internal static void ConfigureOrders(this ModelBuilder model)
    {
        const string statuses = "status IN ('pending','confirmed','preparing','outForDelivery','delivered','cancelled','rejected','deliveryFailed')";
        var order = model.Entity<Order>();
        order.ToTable("orders", t =>
        {
            t.HasCheckConstraint("ck_orders_assignment",
                "(courier_user_id IS NULL) = (assignment_id IS NULL)");
            t.HasCheckConstraint("ck_orders_status", statuses);
            t.HasCheckConstraint("ck_orders_total", "total > 0 AND total <> 'NaN'::numeric");
        });
        order.ToTable(t => t.HasCheckConstraint("ck_order_source_identity",
            "(source = 'app' AND user_id IS NOT NULL) OR (source = 'phone' AND user_id IS NULL AND guest_name IS NOT NULL AND guest_phone IS NOT NULL)"));
        order.HasIndex(x => new { x.StoreId, x.IdempotencyKey }).IsUnique().HasFilter("source = 'phone'");
        order.Property(x => x.Status).IsConcurrencyToken();
        order.Property(x => x.AssignmentId).IsConcurrencyToken();
        order.HasOne<StoreStaff>().WithMany()
            .HasForeignKey(x => new { x.StoreId, x.CourierUserId }).OnDelete(DeleteBehavior.Restrict);
        order.HasIndex(x => new { x.StoreId, x.CourierUserId, x.OrderNumber });
        order.HasIndex(x => x.StoreId);
        order.HasIndex(x => new { x.StoreId, x.OrderNumber });
        order.Property(x => x.Total).HasPrecision(18, 2);
        order.Property(x => x.CustomerNote).HasMaxLength(500);
        order.Property(x => x.RequestHash).HasMaxLength(64);
        order.Property(x => x.OrderNumber).UseIdentityAlwaysColumn();
        order.HasIndex(x => x.OrderNumber).IsUnique();
        order.HasIndex(x => new { x.UserId, x.IdempotencyKey }).IsUnique().HasDatabaseName("ux_orders_retry");
        order.HasIndex(x => new { x.UserId, x.OrderNumber });
        order.HasOne<UserAccount>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Restrict);
        order.HasOne<Store>().WithMany().HasForeignKey(x => x.StoreId).OnDelete(DeleteBehavior.Restrict);
        order.HasMany(x => x.Items).WithOne().HasForeignKey(x => x.OrderId);
        order.HasMany(x => x.History).WithOne().HasForeignKey(x => x.OrderId);
        order.HasOne(x => x.Address).WithOne().HasForeignKey<OrderAddress>(x => x.OrderId);
        order.HasOne(x => x.Payment).WithOne().HasForeignKey<PaymentRecord>(x => x.OrderId);

        var item = model.Entity<OrderItem>();
        item.ToTable("order_items", t => t.HasCheckConstraint("ck_order_items_values",
            "quantity BETWEEN 1 AND 999 AND unit_price > 0 AND unit_price <> 'NaN'::numeric"));
        item.HasKey(x => new { x.OrderId, x.ProductId });
        item.Property(x => x.UnitPrice).HasPrecision(12, 2);
        item.HasOne<Product>().WithMany().HasForeignKey(x => x.ProductId).OnDelete(DeleteBehavior.Restrict);
        model.Entity<OrderAddress>().ToTable("order_addresses").HasKey(x => x.OrderId);
        model.Entity<PaymentRecord>().ToTable("payment_records").HasKey(x => x.OrderId);
        model.Entity<OrderStatusHistory>().ToTable("order_status_history",
            t => t.HasCheckConstraint("ck_order_history_status", statuses));

        foreach (var type in new[] { typeof(Order), typeof(OrderItem), typeof(OrderAddress),
                     typeof(PaymentRecord), typeof(OrderStatusHistory) })
            foreach (var property in model.Entity(type).Metadata.GetProperties())
                property.SetColumnName(JsonNamingPolicy.SnakeCaseLower.ConvertName(property.Name));
    }
}
