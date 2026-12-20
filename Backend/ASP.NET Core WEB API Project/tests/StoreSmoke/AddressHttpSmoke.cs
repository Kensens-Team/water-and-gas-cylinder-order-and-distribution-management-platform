using System.Globalization;
using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Stores;

internal static class AddressHttpSmoke
{
    internal static async Task CheckAsync(HttpClient http, PlatformDbContext db, JsonElement auth, Guid storeId)
    {
        static void Check(bool ok, string description)
        {
            if (!ok) throw new Exception(description);
        }

        async Task<JsonElement> Get(string path) => await http.GetFromJsonAsync<JsonElement>(path);
        async Task<JsonElement> Save(object body, string? error = null)
        {
            using var response = await http.PostAsJsonAsync("/auth/addresses", body);
            var result = await response.Content.ReadFromJsonAsync<JsonElement>();
            Check(error == null
                ? response.StatusCode == HttpStatusCode.Created
                : response.StatusCode == HttpStatusCode.BadRequest && result.GetProperty("error").GetString() == error,
                $"Expected {error ?? "201"}, got {response.StatusCode}: {result}");
            return result;
        }

        using var source = JsonDocument.Parse(File.ReadAllBytes(Path.Combine(AppContext.BaseDirectory,
            "Data", "Locations", "kktc-locations.json")));
        async Task<Guid[]> Options(string path, string group, string? parentKey = null, Guid? parent = null)
        {
            var expected = source.RootElement.GetProperty(group).EnumerateArray()
                .Where(e => e.GetProperty("isActive").GetBoolean() &&
                    (parentKey == null || e.GetProperty(parentKey).GetGuid() == parent))
                .OrderBy(e => e.GetProperty("nameTr").GetString(), StringComparer.Create(new CultureInfo("tr-TR"), true))
                .ThenBy(e => e.GetProperty("id").GetGuid()).ToArray();
            var items = (await Get(path)).GetProperty("items").EnumerateArray().ToArray();
            Check(items.Length == expected.Length, path);
            for (var index = 0; index < items.Length; index++)
            {
                var row = items[index];
                Check(row.GetProperty("id").GetGuid() == expected[index].GetProperty("id").GetGuid() &&
                    row.GetProperty("name").GetString() == expected[index].GetProperty("nameTr").GetString() &&
                    (parent == null ? row.GetProperty("parentId").ValueKind == JsonValueKind.Null :
                        row.GetProperty("parentId").GetGuid() == parent), path);
            }
            return items.Select(i => i.GetProperty("id").GetGuid()).ToArray();
        }

        var districts = await Options("/locations/districts", "districts");
        var regions = 0;
        var neighborhoods = 0;
        foreach (var d in districts)
        {
            var children = await Options($"/locations/subdistricts?districtId={d}", "subdistricts", "districtId", d);
            regions += children.Length;
            foreach (var r in children)
                neighborhoods += (await Options($"/locations/neighborhoods?subdistrictId={r}",
                    "neighborhoods", "subdistrictId", r)).Length;
        }
        foreach (var path in new[] { "/locations/subdistricts", "/locations/subdistricts?districtId=bad",
            $"/locations/neighborhoods?subdistrictId={districts[0]}" })
        {
            using var response = await http.GetAsync(path);
            Check(response.StatusCode == HttpStatusCode.BadRequest, path);
        }
        Console.WriteLine($"PASS dropdown hierarchy, Turkish order and counts {districts.Length}/{regions}/{neighborhoods}");

        const string district = "573afe33-8dc4-5633-95cd-28f0add67c21";
        const string region = "4509821b-0899-5228-a0e6-ad17468d9862";
        const string neighborhood = "d3879649-b0f0-5d1a-bd01-337e0ff50c03";
        const string lefkosa = "87fbe00f-fd9b-56c4-bccc-7921eac5874e";
        const string manual = "b361d485-7973-5cf0-b990-eba95373ecef";
        var body = new
        {
            name = "Evim", districtId = district, subdistrictId = region, neighborhoodId = neighborhood,
            streetAddress = "Salamis Yolu", buildingNumber = "12", floor = "2", apartment = "5",
            addressDetails = "Akdeniz Apartmanı, B blok, arka giriş", latitude = 35.1282, longitude = 33.936
        };
        using var anonymous = new HttpClient { BaseAddress = http.BaseAddress };
        using var denied = await anonymous.PostAsJsonAsync("/auth/addresses", body);
        Check(denied.StatusCode == HttpStatusCode.Unauthorized, "anonymous save");
        var resolved = await Get("/locations/resolve?latitude=35.1282&longitude=33.936");
        Check(resolved.GetProperty("subdistrict").GetProperty("id").GetString() == region &&
              resolved.GetProperty("neighborhood").GetProperty("id").GetString() == neighborhood, "resolve hierarchy");
        Check((await Get("/locations/search?q=Karakol")).GetProperty("items").GetArrayLength() > 0, "search");
        await Save(new { body.name, body.streetAddress, body.latitude, body.longitude, body.districtId,
            userId = Guid.NewGuid() }, "invalid_delivery_address");
        await Save(body with { addressDetails = new string('a', 501) }, "invalid_delivery_address");
        await Save(body with { districtId = "bad" }, "INVALID_LOCATION_HIERARCHY");
        await Save(body with { subdistrictId = "ae184ff1-8f64-5b04-bb5b-424ab75f5156" }, "INVALID_LOCATION_HIERARCHY");
        await Save(body with { districtId = lefkosa }, "INVALID_LOCATION_HIERARCHY");
        await Save(body with { neighborhoodId = "0e95e66f-6baf-5923-9016-2414ae4135c8" }, "LOCATION_MISMATCH");
        await Save(body with { latitude = 35.3396291, longitude = 33.3205287 }, "LOCATION_MISMATCH");
        await Save(body with { latitude = 0, longitude = 0 }, "OUTSIDE_SERVICE_AREA");
        var empty = await Get("/auth/session");
        Check(auth.GetProperty("nextStep").GetString() == "deliveryAddress" &&
            empty.GetProperty("nextStep").GetString() == "deliveryAddress" &&
            empty.GetProperty("addresses").GetArrayLength() == 0, "temporary location wrote an address");

        var saved = await Save(body);
        var owner = auth.GetProperty("user").GetProperty("id").GetGuid();
        Check(saved.GetProperty("userId").GetGuid() == owner, "wrong address owner");
        var session = await Get("/auth/session");
        Check(session.GetProperty("nextStep").GetString() == "home", "session nextStep");
        foreach (var row in new[] { saved, session.GetProperty("addresses")[0],
            (await Get("/auth/addresses")).GetProperty("items")[0] })
            Check(row.GetProperty("addressDetails").GetString() == body.addressDetails &&
                row.GetProperty("id").GetGuid() == saved.GetProperty("id").GetGuid(), "details missing");
        var manualBody = body with { districtId = lefkosa, subdistrictId = "175559c3-b5aa-5e5c-94af-22d3022b6bb0",
            neighborhoodId = manual, latitude = 35.1758659, longitude = 33.3612201, addressDetails = new string('ş', 500) };
        await Save(manualBody with { neighborhoodId = "8b658811-3730-5891-b02b-30b7d336b396" },
            "INVALID_LOCATION_HIERARCHY");
        var chosen = await Save(manualBody);
        Check(chosen.GetProperty("neighborhoodId").GetString() == manual &&
            chosen.GetProperty("latitude").GetDouble() == manualBody.latitude &&
            chosen.GetProperty("longitude").GetDouble() == manualBody.longitude &&
            chosen.GetProperty("addressDetails").GetString() == manualBody.addressDetails, "manual selection changed pin");
        var sparse = await Save(new { manualBody.name, manualBody.districtId, manualBody.streetAddress,
            manualBody.neighborhoodId, manualBody.latitude, manualBody.longitude, addressDetails = (string?)null });
        Check(sparse.GetProperty("subdistrictId").GetString() == manualBody.subdistrictId &&
            sparse.GetProperty("addressDetails").ValueKind == JsonValueKind.Null, "parent inference or null details");
        var legacy = await Save(new { body.name, body.streetAddress, body.latitude, body.longitude, body.districtId });
        Check(legacy.GetProperty("subdistrictId").GetString() == region &&
            legacy.GetProperty("neighborhoodId").GetString() == neighborhood &&
            legacy.GetProperty("addressDetails").ValueKind == JsonValueKind.Null, "legacy address body");
        var area = new StoreServiceArea { StoreId = storeId, LocationId = Guid.Parse(manual), IsActive = true };
        db.Add(area);
        await db.SaveChangesAsync();
        var stores = await Get("/stores?addressId=" + chosen.GetProperty("id").GetString());
        Check(stores.GetProperty("items").GetArrayLength() == 1 &&
            stores.GetProperty("items")[0].GetProperty("id").GetGuid() == storeId, "manual service area");
        db.Remove(area);
        await db.SaveChangesAsync();
        Console.WriteLine("PASS address errors, ownership, session, 500/501, missing geometry and store coverage");
    }
}
