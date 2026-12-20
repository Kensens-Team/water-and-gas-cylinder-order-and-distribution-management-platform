using System.Text.Json.Serialization;

namespace WaterDeliveryPlatform.Orders;

[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]
public sealed record AssignCourierRequest(Guid CourierUserId, Guid? ExpectedAssignmentId = null);

[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]
public sealed record DeliveryStepRequest(Guid AssignmentId);

public sealed record PartnerStoreDto(Guid StoreId, string Name, string Role);
public sealed record CourierDto(Guid CourierUserId, string DisplayTitle, string? FirstName, string? LastName);
public sealed record PartnerOrderSummary(Guid Id, long OrderNumber, string Status, string Source,
    DateTimeOffset CreatedAtUtc, decimal Total, string Currency, Guid? CourierUserId, Guid? AssignmentId, int? RoutePosition);
public sealed record PartnerOrderPage(PartnerOrderSummary[] Items, long? NextBefore);
public sealed record PartnerOrderDetail(OrderDto Order, string Source, Guid? CourierUserId, Guid? AssignmentId, string? GuestName, string? GuestPhone);
