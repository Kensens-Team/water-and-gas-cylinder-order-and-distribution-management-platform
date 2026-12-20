using WaterDeliveryPlatform.Accounts;

namespace WaterDeliveryPlatform.Orders;

public sealed class OrderAddress
{
    public Guid OrderId { get; init; }
    public Guid AddressId { get; init; }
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
    public double? Latitude { get; init; }
    public double? Longitude { get; init; }

    public static OrderAddress From(DeliveryAddress address) => new()
    {
        AddressId = address.Id,
        Name = address.Name,
        StreetAddress = address.StreetAddress,
        AddressDetails = address.AddressDetails,
        DistrictId = address.DistrictId,
        DistrictName = address.DistrictName,
        SubdistrictId = address.SubdistrictId,
        SubdistrictName = address.SubdistrictName,
        NeighborhoodId = address.NeighborhoodId,
        NeighborhoodName = address.NeighborhoodName,
        BuildingNumber = address.BuildingNumber,
        Floor = address.Floor,
        Apartment = address.Apartment,
        Latitude = address.Latitude,
        Longitude = address.Longitude,
    };
}
