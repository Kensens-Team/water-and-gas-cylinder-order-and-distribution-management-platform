using System.Diagnostics;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Stores;

internal static class StoreHttpSmoke
{
    internal static async Task RunAsync(PlatformDbContext db, string connection, Guid open, Guid paused,
        Guid foreignAddress, Guid water)
    {
        var start = new ProcessStartInfo("dotnet")
        {
            WorkingDirectory = AppContext.BaseDirectory,
            RedirectStandardOutput = true,
            UseShellExecute = false,
            ArgumentList = { "WaterDeliveryPlatform.dll", "--urls", "http://127.0.0.1:0" }
        };
        start.Environment["ConnectionStrings__Postgres"] = connection;
        start.Environment["DOTNET_ENVIRONMENT"] = "Development";
        start.Environment["ASPNETCORE_ENVIRONMENT"] = "Development";
        start.Environment["PhoneVerification__Provider"] = "Development";
        start.Environment["PhoneVerification__Development__Code"] = "123456";
        start.Environment["PhoneVerification__SendEnabled"] = "false";
        start.Environment["Logging__LogLevel__Microsoft.Hosting.Lifetime"] = "Information";
        using var server = Process.Start(start)!;
        try
        {
            const string prefix = "Now listening on: ";
            using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(30));
            string? line;
            while ((line = await server.StandardOutput.ReadLineAsync(timeout.Token)) != null &&
                   !line.Contains(prefix)) { }
            if (line == null) throw new Exception("Test API failed to start");
            var url = line.Split(prefix)[1].Trim();
            var output = server.StandardOutput.ReadToEndAsync();
            using var http = new HttpClient { BaseAddress = new Uri(url) };
            try
            {
                await CheckAsync(http, db, open, paused, foreignAddress, water);
            }
            catch
            {
                server.Kill();
                Console.Error.WriteLine((await output).Split("fail:").Last().TakeLast(2500).ToArray());
                throw;
            }
        }
        finally
        {
            if (!server.HasExited) server.Kill();
            await server.WaitForExitAsync();
        }
    }

    private static async Task CheckAsync(HttpClient http, PlatformDbContext db, Guid open, Guid paused,
        Guid foreignAddress, Guid water)
    {
        async Task<JsonElement> Get(string path, int status = 200)
        {
            using var response = await http.GetAsync(path);
            if ((int)response.StatusCode != status || response.Headers.CacheControl?.NoStore != true)
                throw new Exception($"{path}: expected {status} no-store, got {response.StatusCode} " +
                    (await response.Content.ReadAsStringAsync()).Split("HEADERS")[0].Split("\n")[0]);
            return status == 200 ? await response.Content.ReadFromJsonAsync<JsonElement>() : default;
        }

        async Task<JsonElement> Post(string path, object value)
        {
            using var response = await http.PostAsJsonAsync(path, value);
            response.EnsureSuccessStatusCode();
            return await response.Content.ReadFromJsonAsync<JsonElement>();
        }

        await Get($"/stores?addressId={foreignAddress}", 401);
        await Get($"/stores/{open}/products?addressId={foreignAddress}", 401);
        var challenge = await Post("/auth/phone/start", new { phoneNumber = "+12025550129" });
        var auth = await Post("/auth/phone/verify", new { challengeId = challenge.GetProperty("challengeId"), code = "123456" });
        http.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", auth.GetProperty("sessionToken").GetString());
        await AddressHttpSmoke.CheckAsync(http, db, auth, open);
        await Get("/stores", 400);
        await Get("/stores?addressId=bad", 400);
        await Get($"/stores/{open}/products", 400);
        await Get($"/stores?addressId={foreignAddress}", 404);
        await Get($"/stores/{open}/products?addressId={foreignAddress}", 404);
        await Get($"/stores?addressId={Guid.NewGuid()}", 404);
        Console.WriteLine("PASS HTTP authentication and address ownership");

        async Task<Guid> Address(double latitude, double longitude)
        {
            var pin = await http.GetFromJsonAsync<JsonElement>(
                FormattableString.Invariant($"/locations/resolve?latitude={latitude}&longitude={longitude}"));
            var saved = await Post("/auth/addresses", new
            {
                name = "Test", streetAddress = "Test", latitude, longitude,
                districtId = pin.GetProperty("district").GetProperty("id")
            });
            return saved.GetProperty("id").GetGuid();
        }

        var address = await Address(35.1205261, 33.9387919);
        var outside = await Address(35.3396291, 33.3205287);
        var list = $"/stores?addressId={address}";
        string Products(Guid id) => $"/stores/{id}/products?addressId={address}";
        if ((await Get($"/stores?addressId={outside}")).GetProperty("items").GetArrayLength() != 0)
            throw new Exception("Unexpected outside coverage");
        await Get($"/stores/{open}/products?addressId={outside}", 404);
        await Get(Products(Guid.NewGuid()), 404);

        await db.StoreWorkingHours.ExecuteDeleteAsync();
        foreach (var id in new[] { open, paused })
            for (var day = 1; day <= 7; day++)
                db.Add(new StoreWorkingHours { StoreId = id, IsoWeekday = day, StartMinute = 0, EndMinute = 1440 });
        await db.SaveChangesAsync();
        var items = (await Get(list)).GetProperty("items");
        if (items.GetArrayLength() != 2 || !items[0].GetProperty("isOpen").GetBoolean() ||
            items[0].GetProperty("statusLabel").GetString() != "Açık" ||
            items[1].GetProperty("isOpen").GetBoolean() || items[1].GetProperty("statusLabel").GetString() != "Kapalı")
            throw new Exception(items.ToString());

        foreach (var id in new[] { open, paused })
        {
            var result = await Get(Products(id));
            var products = result.GetProperty("items");
            if (result.GetProperty("store").GetProperty("isOpen").GetBoolean() != (id == open) ||
                products.GetArrayLength() != 1 || products[0].GetProperty("id").GetGuid() != water ||
                !products[0].GetProperty("imagePng").GetBytesFromBase64().SequenceEqual(
                    File.ReadAllBytes(Path.Combine(AppContext.BaseDirectory, "firma-a-19l.png"))) ||
                products[0].GetProperty("priceTry").GetDecimal() != (id == open ? 1.25m : 2m) ||
                products[0].GetProperty("currency").GetString() != "TRY")
                throw new Exception(result.ToString());
        }
        Console.WriteLine("PASS HTTP address coverage, open/paused labels and branch prices");
        await OrderHttpSmoke.CheckAsync(http, db, open, paused, address, outside, foreignAddress, water);
        var saved = db.DeliveryAddresses.Where(x => x.Id == address);
        var locality = await saved.SingleAsync();
        var moreSpecific = locality.NeighborhoodId ?? locality.SubdistrictId ??
            throw new Exception("Test pin needs a second coverage level");
        db.Add(new StoreServiceArea { StoreId = open, LocationId = moreSpecific, IsActive = true });
        await db.SaveChangesAsync();
        if ((await Get(list)).GetProperty("items").GetArrayLength() != 2)
            throw new Exception("Duplicate store for overlapping areas");
        await db.StoreServiceAreas.Where(x => x.StoreId == open && x.LocationId != moreSpecific)
            .ExecuteUpdateAsync(u => u.SetProperty(x => x.IsActive, false));
        await saved.ExecuteUpdateAsync(u => u.SetProperty(x => x.DistrictId, (Guid?)null)
            .SetProperty(x => x.SubdistrictId, (Guid?)null).SetProperty(x => x.NeighborhoodId, (Guid?)null));
        await Get(Products(open));
        await saved.ExecuteUpdateAsync(u => u.SetProperty(x => x.Latitude, 0.0));
        if ((await Get(list)).GetProperty("items").GetArrayLength() != 0)
            throw new Exception("Unresolved pin matched");
        await Get(Products(open), 404);
        await saved.ExecuteUpdateAsync(u => u.SetProperty(x => x.Latitude, locality.Latitude));

        var expired = DateTimeOffset.UtcNow.AddMinutes(-1);
        await db.Stores.Where(x => x.Id == paused).ExecuteUpdateAsync(u => u.SetProperty(x => x.PausedUntilUtc, expired));
        if (!(await Get(Products(paused))).GetProperty("store").GetProperty("isOpen").GetBoolean())
            throw new Exception("Expired pause still active");
        await db.Stores.Where(x => x.Id == paused).ExecuteUpdateAsync(u => u.SetProperty(x => x.IsActive, false));
        await Get(Products(paused), 404);
        await db.Stores.Where(x => x.Id == paused).ExecuteUpdateAsync(u => u.SetProperty(x => x.IsActive, true));
        Console.WriteLine("PASS HTTP overlapping areas, legacy and invalid pins, expired pause and inactive store");

        await db.StoreWorkingHours.Where(x => x.StoreId == open).ExecuteDeleteAsync();
        await db.StoreProducts.Where(x => x.StoreId == open).ExecuteUpdateAsync(u => u.SetProperty(x => x.IsForSale, false));
        var empty = await Get(Products(open));
        if (empty.GetProperty("items").GetArrayLength() != 0 || empty.GetProperty("store").GetProperty("isOpen").GetBoolean() ||
            (await Get(list)).GetProperty("items").GetArrayLength() != 2)
            throw new Exception("Closed store or unavailable product failed");
        await db.Stores.Where(x => x.Id == open).ExecuteUpdateAsync(u => u.SetProperty(x => x.IsPublished, false));
        await db.StoreServiceAreas.Where(x => x.StoreId == paused).ExecuteUpdateAsync(u => u.SetProperty(x => x.IsActive, false));
        await Get(Products(open), 404);
        await Get(Products(paused), 404);
        if ((await Get(list)).GetProperty("items").GetArrayLength() != 0)
            throw new Exception("Hidden stores listed");
        Console.WriteLine("PASS HTTP closed day, empty catalog, publication and disabled area");
    }
}
