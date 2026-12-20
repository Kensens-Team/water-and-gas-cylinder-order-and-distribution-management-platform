using WaterDeliveryPlatform.Workspace;
using WaterDeliveryPlatform.Orders;
using System.Threading.RateLimiting;
using Microsoft.AspNetCore.Authentication;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Locations;
using WaterDeliveryPlatform.Stores;

var builder = WebApplication.CreateBuilder(args);
var postgres = builder.Configuration.GetConnectionString("Postgres");
if (!string.IsNullOrWhiteSpace(postgres))
{
    builder.Services.AddDbContext<PlatformDbContext>(options => options.UseNpgsql(postgres));
    builder.Services.AddSingleton<LocationCatalog>();
    builder.Services.AddHttpClient<InfobipVerificationProvider>(client =>
        {
            client.Timeout = TimeSpan.FromSeconds(10);
        })
        .ConfigurePrimaryHttpMessageHandler(() => new HttpClientHandler { AllowAutoRedirect = false })
        .RemoveAllLoggers();
    builder.Services.AddKeyedScoped<IPhoneVerificationProvider>("infobip",
        (services, _) => services.GetRequiredService<InfobipVerificationProvider>());
    builder.Services.AddKeyedScoped<IPhoneVerificationProvider>("development",
        (services, _) => new DevelopmentPhoneVerificationProvider(
            services.GetRequiredService<IConfiguration>(), services.GetRequiredService<IWebHostEnvironment>()));
    builder.Services.AddScoped<IPhoneVerificationProvider>(services =>
    {
        var providerName = builder.Configuration["PhoneVerification:Provider"]?.Trim().ToLowerInvariant();
        return services.GetKeyedService<IPhoneVerificationProvider>(providerName ?? "disabled")
            ?? new DisabledPhoneVerificationProvider();
    });
    builder.Services.AddAuthentication()
        .AddScheme<AuthenticationSchemeOptions, AccountAuthentication>(PartnerAccess.Scheme, _ => { })
        .AddScheme<AuthenticationSchemeOptions, AccountAuthentication>(AccountAuthentication.SchemeName, _ => { });
    builder.Services.AddAuthorizationBuilder()
        .AddPolicy(PartnerAccess.Scheme, policy => policy
            .AddAuthenticationSchemes(PartnerAccess.Scheme)
            .RequireAuthenticatedUser())
        .AddPolicy(AccountAuthentication.SchemeName, policy => policy
            .AddAuthenticationSchemes(AccountAuthentication.SchemeName)
            .RequireAuthenticatedUser());
    builder.Services.AddRateLimiter(options =>
    {
        options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
        options.AddPolicy("partner-login", context => PhoneRateLimit(context, 10));
        options.AddPolicy("phone-start", context => PhoneRateLimit(context, 5));
        options.AddPolicy("phone-verify", context => PhoneRateLimit(context, 20));
        options.AddPolicy("location-search", context => PhoneRateLimit(context, 60));
        options.AddPolicy("location-resolve", context => PhoneRateLimit(context, 120));
    });
}

var app = builder.Build();

app.MapGet("/health", () => Results.Ok(new { status = "ok" }));

if (!string.IsNullOrWhiteSpace(postgres))
{
    app.Use(async (context, next) =>
    {
        if (context.Request.Path.StartsWithSegments("/auth") ||
            context.Request.Path.StartsWithSegments("/partner") ||
            context.Request.Path.StartsWithSegments("/orders") ||
            context.Request.Path.StartsWithSegments("/stores"))
        {
            context.Response.Headers.CacheControl = "no-store";
            if (!context.Request.IsHttps &&
                (!app.Environment.IsDevelopment() ||
                 !System.Net.IPAddress.IsLoopback(context.Connection.RemoteIpAddress ?? System.Net.IPAddress.Any)))
            {
                context.Response.StatusCode = StatusCodes.Status400BadRequest;
                return;
            }
        }

        await next(context);
    });
    app.UseRateLimiter();
    app.UseAuthentication();
    app.UseAuthorization();
    app.MapAccountEndpoints();
    app.MapStoreEndpoints();
    app.MapOrderEndpoints();
    app.MapPartnerAccess();
    app.MapWorkspace();
    app.MapPartnerOrderEndpoints();
}

app.Run();

static RateLimitPartition<string> PhoneRateLimit(HttpContext context, int permits) =>
    RateLimitPartition.GetFixedWindowLimiter(
        context.Connection.RemoteIpAddress?.ToString() ?? "unknown",
        _ => new FixedWindowRateLimiterOptions
        {
            PermitLimit = permits,
            Window = TimeSpan.FromMinutes(1)
        });
