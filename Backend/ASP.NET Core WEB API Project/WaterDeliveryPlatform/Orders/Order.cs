namespace WaterDeliveryPlatform.Orders;

public sealed class Order
{
    public Guid Id { get; init; } = Guid.NewGuid();
    public long OrderNumber { get; private set; }
    public required Guid? UserId { get; init; }
    public string? GuestName { get; init; }
    public string? GuestPhone { get; init; }
    public int? RoutePosition { get; set; }
    public required Guid StoreId { get; init; }
    public Guid? CourierUserId { get; set; }
    public Guid? AssignmentId { get; set; }
    public required string StoreName { get; init; }
    public required Guid IdempotencyKey { get; init; }
    public required string RequestHash { get; init; }
    public required OrderAddress Address { get; init; }
    public required List<OrderItem> Items { get; init; }
    public required decimal Total { get; init; }
    public string? CustomerNote { get; init; }
    public string Source { get; init; } = "app";
    public string Status { get; set; } = "pending";
    public DateTimeOffset CreatedAtUtc { get; init; } = DateTimeOffset.UtcNow;
    public List<OrderStatusHistory> History { get; init; } = [];
    public PaymentRecord Payment { get; init; } = new();
}

public sealed class PaymentRecord
{
    public Guid OrderId { get; init; }
    public string Method { get; init; } = "cash";
    public string Status { get; init; } = "unpaid";
}

public sealed class OrderStatusHistory
{
    public long Id { get; init; }
    public Guid OrderId { get; init; }
    public required string Status { get; init; }
    public DateTimeOffset AtUtc { get; init; } = DateTimeOffset.UtcNow;
}
