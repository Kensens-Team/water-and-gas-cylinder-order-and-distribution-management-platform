namespace WaterDeliveryPlatform.Accounts;

public sealed class UserAccount
{
    public Guid Id { get; init; } = Guid.NewGuid();
    public bool IsPartner { get; init; }
    public string? PhoneNumber { get; init; }
    public DateTimeOffset? PhoneVerifiedAtUtc { get; set; }
    public string? FirstName { get; set; }
    public string? LastName { get; set; }
    public string? Email { get; set; }
    public DateTimeOffset CreatedAtUtc { get; init; } = DateTimeOffset.UtcNow;
}
