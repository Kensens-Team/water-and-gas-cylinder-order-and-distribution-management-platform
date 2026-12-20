using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Data;

internal static class OrderHttpSmoke
{
    internal static async Task CheckAsync(HttpClient http, PlatformDbContext db, Guid open, Guid paused,
        Guid address, Guid outside, Guid foreign, Guid water)
    {
        int calls = 0, created = 0;
        async Task<JsonElement> Send(string path, int expected, object? body = null, Guid? key = null,
            HttpClient? client = null)
        {
            using var request = new HttpRequestMessage(body == null ? HttpMethod.Get : HttpMethod.Post, path);
            if (body != null) request.Content = JsonContent.Create(body);
            if (key != null) request.Headers.Add("Idempotency-Key", key.ToString());
            using var response = await (client ?? http).SendAsync(request);
            if ((int)response.StatusCode != expected && !(expected == 201 && (int)response.StatusCode == 200))
                throw new Exception($"{path} expected {expected}, got {response.StatusCode}");
            if ((int)response.StatusCode == 201) Interlocked.Increment(ref created);
            Interlocked.Increment(ref calls);
            return expected >= 400 ? default : await response.Content.ReadFromJsonAsync<JsonElement>();
        }
        object Body(Guid store, Guid addr, int count = 2, string? quote = null) => new
        {
            storeId = store, addressId = addr, paymentMethod = "cash", quoteId = quote,
            items = new[] { new { productId = water, quantity = count } }
        };
        using var other = new HttpClient { BaseAddress = http.BaseAddress };
        await Send("/orders", 401, client: other);
        await Send("/orders/latest", 404);
        var body = Body(open, address);
        await Send("/orders", 400, body);
        await Send("/orders", 400, Body(open, address, 0), Guid.NewGuid());
        await Send("/orders", 404, Body(open, foreign), Guid.NewGuid());
        await Send("/orders", 404, Body(open, outside), Guid.NewGuid());
        await Send("/orders", 409, Body(paused, address), Guid.NewGuid());
        await Send("/orders", 400, new { userId = Guid.NewGuid(), total = 1 }, Guid.NewGuid());
        var preview = await Send("/orders/preview", 200, body);
        if (preview.GetProperty("total").GetDecimal() != 2.5m || await db.Orders.AnyAsync()) throw new Exception("preview");
        var quote = preview.GetProperty("quoteId").GetString();
        var key = Guid.NewGuid();
        var confirmed = Body(open, address, 2, quote);
        // Force a dependent insert to fail after the order header was inserted.
        await db.Database.ExecuteSqlRawAsync("ALTER TABLE payment_records ADD CONSTRAINT force_failure CHECK (false)");
        await Send("/orders", 500, confirmed, key);
        await db.Database.ExecuteSqlRawAsync("ALTER TABLE payment_records DROP CONSTRAINT force_failure");
        if (await db.Orders.AnyAsync()) throw new Exception("incomplete rollback");
        var results = await Task.WhenAll(Enumerable.Range(0, 5).Select(_ => Send("/orders", 201, confirmed, key)));
        var id = results[0].GetProperty("id").GetGuid();
        if (created != 1 || results.Any(o => o.GetProperty("id").GetGuid() != id) || await db.Orders.CountAsync() != 1)
            throw new Exception("duplicate order");
        await Send("/orders", 409, Body(open, address, 3), key);
        var path = $"/orders/{id}";
        var challenge = await Send("/auth/phone/start", 202, new { phoneNumber = "+12025550128" }, client: other);
        var auth = await Send("/auth/phone/verify", 200,
            new { challengeId = challenge.GetProperty("challengeId"), code = "123456" }, client: other);
        other.DefaultRequestHeaders.Authorization = new("Bearer", auth.GetProperty("sessionToken").GetString());
        await Send(path, 404, client: other);
        await Send(path + "/cancel", 404, new {}, client: other);
        await Send(path + "/reorder", 404, new { addressId = address }, client: other);
        if ((await Send("/orders", 200, client: other)).GetProperty("items").GetArrayLength() != 0)
            throw new Exception("ownership");
        var product = db.StoreProducts.Where(x => x.StoreId == open && x.ProductId == water);
        var saved = db.DeliveryAddresses.Where(x => x.Id == address);
        await product.ExecuteUpdateAsync(u => u.SetProperty(x => x.PriceTry, 5m));
        await Send("/orders", 409, confirmed, Guid.NewGuid());
        await saved.ExecuteUpdateAsync(u => u.SetProperty(x => x.StreetAddress, "Updated"));
        var detail = await Send(path, 200);
        if (detail.GetProperty("address").GetProperty("streetAddress").GetString() != "Test" ||
            detail.GetProperty("total").GetDecimal() != 2.5m ||
            detail.GetProperty("paymentStatus").GetString() != "unpaid") throw new Exception("snapshot");
        var retry = await Send(path + "/reorder", 200, new { addressId = address });
        if (retry.GetProperty("total").GetDecimal() != 10m || await db.Orders.CountAsync() != 1)
            throw new Exception("reorder");
        await Send("/orders", 200, confirmed, key);
        await Send(path + "/cancel", 200, new {});
        var cancelled = await Send(path + "/cancel", 200, new {});
        if (cancelled.GetProperty("history").GetArrayLength() != 2 ||
            cancelled.GetProperty("status").GetString() != "cancelled") throw new Exception("cancel");
        var second = await Send("/orders", 201, body, Guid.NewGuid());
        var latest = await Send("/orders/latest", 200);
        var page = await Send("/orders?limit=1", 200);
        var next = await Send("/orders?before=" + page.GetProperty("nextBefore").GetInt64(), 200);
        if (latest.GetProperty("id").GetGuid() != second.GetProperty("id").GetGuid() ||
            next.GetProperty("items")[0].GetProperty("id").GetGuid() != id) throw new Exception("pagination");
        await db.Orders.Where(o => o.Status == "pending").ExecuteUpdateAsync(u => u.SetProperty(o => o.Status, "confirmed"));
        await Send("/orders/" + second.GetProperty("id").GetGuid() + "/cancel", 409, new {});
        await product.ExecuteUpdateAsync(u => u.SetProperty(x => x.IsForSale, false));
        await Send("/orders", 409, body, Guid.NewGuid());
        await product.ExecuteUpdateAsync(u => u.SetProperty(x => x.IsForSale, true).SetProperty(x => x.PriceTry, 1.25m));
        await saved.ExecuteUpdateAsync(u => u.SetProperty(x => x.StreetAddress, "Test"));
        Console.WriteLine($"PASS Order flow ({calls} HTTP requests including second login)");
    }
}
