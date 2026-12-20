using System.Text.Json.Serialization;

namespace WaterDeliveryPlatform.Orders;

[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]
public sealed record OrderLineRequest(Guid ProductId, int Quantity);

[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]
public sealed record CreateOrderRequest(Guid StoreId, Guid AddressId, string PaymentMethod,
    OrderLineRequest[] Items, string? CustomerNote = null, string? QuoteId = null);

[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]
public sealed record ReorderRequest(Guid AddressId);

public sealed record OrderLineDto(Guid ProductId, string ProductName, string Brand, int Quantity,
    decimal UnitPrice, decimal LineTotal);
public sealed record StatusDto(string Status, DateTimeOffset AtUtc);
public sealed record OrderPreviewDto(Guid StoreId, string StoreName, Guid AddressId,
    string PaymentMethod, string? CustomerNote, OrderLineDto[] Items, decimal Subtotal,
    decimal DepositTotal, decimal Total, string Currency, string QuoteId);
public sealed record OrderDto(Guid Id, long OrderNumber, Guid StoreId, string StoreName,
    string Status, DateTimeOffset CreatedAtUtc, string PaymentMethod, string PaymentStatus,
    string? CustomerNote, OrderLineDto[] Items, decimal Subtotal, decimal DepositTotal,
    decimal Total, string Currency, OrderAddress Address, StatusDto[] History);
public sealed record OrderPage(OrderDto[] Items, long? NextBefore);
