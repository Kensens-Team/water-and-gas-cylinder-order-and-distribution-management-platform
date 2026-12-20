using System.Security.Claims;
using System.Security.Cryptography;
using System.Text;
using System.Text.Encodings.Web;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.WebUtilities;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;
using WaterDeliveryPlatform.Data;

namespace WaterDeliveryPlatform.Accounts;

internal sealed class AccountAuthentication(
    IOptionsMonitor<AuthenticationSchemeOptions> options,
    ILoggerFactory logger,
    UrlEncoder encoder,
    PlatformDbContext db) : AuthenticationHandler<AuthenticationSchemeOptions>(options, logger, encoder)
{
    public const string SchemeName = "AccountSession";
    public const string SessionHashClaim = "session_hash";

    public static string NewToken() => WebEncoders.Base64UrlEncode(RandomNumberGenerator.GetBytes(32));

    public static string HashToken(string token) =>
        Convert.ToHexString(SHA256.HashData(Encoding.ASCII.GetBytes(token)));

    protected override async Task<AuthenticateResult> HandleAuthenticateAsync()
    {
        var header = Request.Headers.Authorization.ToString();
        if (!header.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase))
        {
            return AuthenticateResult.NoResult();
        }

        var token = header[7..];
        if (token.Length != 43 || token.Any(c => !char.IsAsciiLetterOrDigit(c) && c is not '-' and not '_'))
        {
            return AuthenticateResult.Fail("Invalid session.");
        }

        var hash = HashToken(token);
        var now = DateTimeOffset.UtcNow;
        var session = Scheme.Name == PartnerAccess.Scheme
            ? await (from s in db.PartnerSessions
                     join c in db.PartnerCredentials on s.UserId equals c.UserId
                     where s.TokenHash == hash && s.ExpiresAtUtc > now && c.IsActive &&
                           db.Users.Any(u => u.Id == s.UserId && u.IsPartner)
                     select new { s.UserId }).SingleOrDefaultAsync(Context.RequestAborted)
            : await db.AccountSessions.Where(s => s.TokenHash == hash && s.ExpiresAtUtc > now && !s.User.IsPartner)
                .Select(s => new { s.UserId }).SingleOrDefaultAsync(Context.RequestAborted);
        if (session is null)
        {
            return AuthenticateResult.Fail("Invalid session.");
        }

        var identity = new ClaimsIdentity([
            new Claim(ClaimTypes.NameIdentifier, session.UserId.ToString()),
            new Claim(SessionHashClaim, hash)
        ], Scheme.Name);
        return AuthenticateResult.Success(new AuthenticationTicket(new ClaimsPrincipal(identity), Scheme.Name));
    }

    protected override async Task HandleChallengeAsync(AuthenticationProperties properties)
    {
        Response.Headers.WWWAuthenticate = "Bearer";
        await base.HandleChallengeAsync(properties);
    }
}
