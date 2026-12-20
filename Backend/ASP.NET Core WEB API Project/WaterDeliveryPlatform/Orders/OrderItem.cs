namespace WaterDeliveryPlatform.Orders;

public sealed class OrderItem
{
    public Guid OrderId { get; init; }
    public required Guid ProductId { get; init; }
    public required string ProductName { get; init; }
    public required string Brand { get; init; }
    public required int Quantity { get; init; }
    public required decimal UnitPrice { get; init; }
    public decimal LineTotal => UnitPrice * Quantity;
}
