namespace WaterDeliveryPlatform.Stores;

public sealed class Product
{
    public Guid Id { get; init; } = Guid.NewGuid();
    public required string Name { get; set; }
    public required string Brand { get; set; }
    public required string Category { get; init; }
    public byte[]? ImagePng { get; set; }
    public int? UnitVolumeMl { get; set; }
    public int? UnitWeightGrams { get; set; }
    public required int PackCount { get; set; }
}

public sealed class StoreProduct
{
    public required Guid StoreId { get; init; }
    public required Guid ProductId { get; init; }
    public required string Category { get; init; }
    public required decimal PriceTry { get; set; }
    public bool IsForSale { get; set; }
}
