namespace WaterDeliveryPlatform.Accounts;

public sealed class DeliveryAddress
{
    public Guid Id { get; init; } = Guid.NewGuid();
    public Guid UserId { get; init; }
    public required string Name { get; init; }
    public required string StreetAddress { get; init; }
    public string? AddressDetails { get; init; }
    public Guid? DistrictId { get; init; }
    public string? DistrictName { get; init; }
    public Guid? SubdistrictId { get; init; }
    public string? SubdistrictName { get; init; }
    public Guid? NeighborhoodId { get; init; }
    public string? NeighborhoodName { get; init; }
    public string? BuildingNumber { get; init; }
    public string? Floor { get; init; }
    public string? Apartment { get; init; }
    public double Latitude { get; init; }
    public double Longitude { get; init; }
    public DateTimeOffset CreatedAtUtc { get; init; } = DateTimeOffset.UtcNow;
}
