using System.Net;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace WaterDeliveryPlatform.Accounts;

internal interface IPhoneVerificationProvider
{
    string Name { get; }
    bool IsEnabled { get; }
    Task<string?> SendAsync(string phoneNumber, CancellationToken cancellationToken);
    Task<bool> VerifyAsync(string reference, string code, CancellationToken cancellationToken);
}

internal sealed class InfobipVerificationProvider(
    HttpClient client, IConfiguration configuration, IWebHostEnvironment environment) : IPhoneVerificationProvider
{
    private static readonly JsonSerializerOptions JsonOptions = new(JsonSerializerDefaults.Web)
    {
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull
    };

    private readonly IConfigurationSection settings = configuration.GetSection("PhoneVerification:Infobip");

    public string Name => "Infobip";

    public bool IsEnabled =>
        configuration.GetValue<bool>("PhoneVerification:SendEnabled") &&
        settings["AllowedRecipient"] is { Length: 13 } recipient &&
        recipient.StartsWith("+905", StringComparison.Ordinal) && recipient[4..].All(char.IsAsciiDigit) &&
        GetBaseUrl() is not null &&
        !string.IsNullOrWhiteSpace(settings["ApiKey"]) &&
        !string.IsNullOrWhiteSpace(settings["ApplicationId"]) &&
        !string.IsNullOrWhiteSpace(settings["MessageId"]);

    public async Task<string?> SendAsync(string phoneNumber, CancellationToken cancellationToken)
    {
        // Require an explicit, exact match before sending any paid traffic.
        if (!IsEnabled || !string.Equals(phoneNumber, settings["AllowedRecipient"], StringComparison.Ordinal))
            return null;

        using var response = await PostAsync("2fa/2/pin?ncNeeded=false", new
        {
            applicationId = settings["ApplicationId"],
            messageId = settings["MessageId"],
            from = string.IsNullOrWhiteSpace(settings["Sender"]) ? null : settings["Sender"],
            to = phoneNumber[1..]
        }, cancellationToken);
        response.EnsureSuccessStatusCode();
        var result = await response.Content.ReadFromJsonAsync<SendResult>(cancellationToken);
        return result is { SmsStatus: "MESSAGE_SENT", PinId.Length: > 0 and <= 128 } ? result.PinId : null;
    }

    public async Task<bool> VerifyAsync(string reference, string code, CancellationToken cancellationToken)
    {
        using var response = await PostAsync($"2fa/2/pin/{Uri.EscapeDataString(reference)}/verify",
            new { pin = code }, cancellationToken);
        if (response.StatusCode is HttpStatusCode.NotFound)
        {
            return false;
        }

        response.EnsureSuccessStatusCode();
        var result = await response.Content.ReadFromJsonAsync<VerifyResult>(cancellationToken);
        return result?.Verified == true;
    }

    private async Task<HttpResponseMessage> PostAsync(string path, object body, CancellationToken cancellationToken)
    {
        using var request = new HttpRequestMessage(HttpMethod.Post, new Uri(GetBaseUrl()!, path));
        request.Headers.Authorization = new AuthenticationHeaderValue("App", settings["ApiKey"]);
        request.Content = new StringContent(JsonSerializer.Serialize(body, JsonOptions), Encoding.UTF8, "application/json");
        return await client.SendAsync(request, cancellationToken);
    }

    private Uri? GetBaseUrl()
    {
        if (!Uri.TryCreate(settings["BaseUrl"], UriKind.Absolute, out var uri) ||
            uri.AbsolutePath != "/" || uri.Query.Length != 0 || uri.Fragment.Length != 0 ||
            uri.UserInfo.Length != 0)
        {
            return null;
        }

        var infobip = uri.Scheme == Uri.UriSchemeHttps &&
            uri.IdnHost.EndsWith(".api.infobip.com", StringComparison.OrdinalIgnoreCase);
        var localDevelopment = environment.IsDevelopment() && uri.IsLoopback &&
            (uri.Scheme == Uri.UriSchemeHttp || uri.Scheme == Uri.UriSchemeHttps);
        return infobip || localDevelopment ? uri : null;
    }

    private sealed record SendResult(string? PinId, string? SmsStatus);
    private sealed record VerifyResult(bool Verified);
}

internal sealed class DisabledPhoneVerificationProvider : IPhoneVerificationProvider
{
    public string Name => "Disabled";
    public bool IsEnabled => false;

    public Task<string?> SendAsync(string phoneNumber, CancellationToken cancellationToken) =>
        Task.FromResult<string?>(null);

    public Task<bool> VerifyAsync(string reference, string code, CancellationToken cancellationToken) =>
        Task.FromResult(false);
}

internal sealed class DevelopmentPhoneVerificationProvider(
    IConfiguration configuration, IWebHostEnvironment environment) : IPhoneVerificationProvider
{
    public string Name => "Development";
    public bool IsEnabled => environment.IsDevelopment() &&
        !configuration.GetValue<bool>("PhoneVerification:SendEnabled");

    public Task<string?> SendAsync(string phoneNumber, CancellationToken cancellationToken) =>
        Task.FromResult<string?>(Guid.NewGuid().ToString("N"));

    public Task<bool> VerifyAsync(string reference, string code, CancellationToken cancellationToken) =>
        Task.FromResult(IsEnabled && code == (configuration["PhoneVerification:Development:Code"] ?? "123456"));
}
