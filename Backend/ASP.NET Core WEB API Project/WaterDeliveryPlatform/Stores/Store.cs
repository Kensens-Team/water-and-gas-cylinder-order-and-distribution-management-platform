namespace WaterDeliveryPlatform.Stores;

public sealed class Store
{
    public Guid Id { get; init; } = Guid.NewGuid();
    public required string Name { get; set; }
    public required string Slug { get; set; }
    public string? LogoUrl { get; set; }
    public required string PhoneNumber { get; set; }
    public string? Email { get; set; }
    public required string StreetAddress { get; set; }
    public required Guid DistrictId { get; set; }
    public Guid? SubdistrictId { get; set; }
    public Guid? NeighborhoodId { get; set; }
    public required double Latitude { get; set; }
    public required double Longitude { get; set; }
    public bool IsActive { get; set; }
    public bool IsPublished { get; set; }
    public DateTimeOffset? PausedUntilUtc { get; set; }
    public string TimeZoneId { get; init; } = "Europe/Nicosia";
    public DateTimeOffset CreatedAtUtc { get; init; } = DateTimeOffset.UtcNow;
    public DateTimeOffset UpdatedAtUtc { get; set; } = DateTimeOffset.UtcNow;
}

public sealed class StoreStaff
{
    public required Guid StoreId { get; init; }
    public required Guid UserId { get; init; }
    public required string Role { get; set; }
    public required string DisplayTitle { get; set; }
    public bool IsActive { get; set; }
}

public sealed class StoreServiceArea
{
    public required Guid StoreId { get; init; }
    public required Guid LocationId { get; init; }
    public bool IsActive { get; set; }
}

public sealed class StoreWorkingHours
{
    public required Guid StoreId { get; init; }
    public required int IsoWeekday { get; init; }
    public required int StartMinute { get; init; }
    public required int EndMinute { get; set; }
}
