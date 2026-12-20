namespace WaterDeliveryPlatform.Accounts;

public sealed class PhoneVerification
{
    public required string PhoneNumber { get; init; }
    public Guid Id { get; init; }
    public required string Provider { get; init; }
    public string? ProviderReference { get; set; }
    public DateTimeOffset ExpiresAtUtc { get; init; }
    public DateTimeOffset NextSendAtUtc { get; init; }
    public DateTimeOffset? ConsumedAtUtc { get; set; }
    public int Attempts { get; set; }
}

public sealed class AccountSession
{
    public required string TokenHash { get; init; }
    public Guid UserId { get; init; }
    public UserAccount User { get; init; } = null!;
    public DateTimeOffset ExpiresAtUtc { get; init; }
}
