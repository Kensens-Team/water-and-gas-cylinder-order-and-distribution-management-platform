using Microsoft.EntityFrameworkCore;
using Npgsql;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Data;
using WaterDeliveryPlatform.Locations;
using WaterDeliveryPlatform.Stores;

if (args.Length != 2 || !Path.IsPathFullyQualified(args[0]) || !Directory.Exists(args[0]))
    throw new ArgumentException("Expected private PostgreSQL socket directory and port.");

var connection = new NpgsqlConnectionStringBuilder
{
    Host = args[0], Port = int.Parse(args[1]), Username = "postgres",
    Database = "store_smoke_" + Guid.NewGuid().ToString("N"), Pooling = false
};
var catalog = new LocationCatalog();
using var db = new PlatformDbContext(new DbContextOptionsBuilder<PlatformDbContext>()
    .UseNpgsql(connection.ConnectionString).Options, catalog);
const string previous = "20261217215703_AddAddressLocalityFields";
const string current = "20261219200927_AddCustomerOrders";
db.Database.Migrate(previous);

var user = new UserAccount { PhoneNumber = "+12025550123" };
var address = new DeliveryAddress { UserId = user.Id, Name = "Test", StreetAddress = "Test" };
db.AddRange(user, new AccountSession { UserId = user.Id, TokenHash = "test" },
    new PhoneVerification { PhoneNumber = user.PhoneNumber, Id = Guid.NewGuid(), Provider = "test" });
db.SaveChanges();
// Insert using the legacy schema before address_details exists.
db.Database.ExecuteSqlInterpolated($"""
    INSERT INTO delivery_addresses (id, user_id, name, street_address, latitude, longitude, created_at_utc)
    VALUES ({address.Id}, {user.Id}, {address.Name}, {address.StreetAddress}, 0, 0, {address.CreatedAtUtc})
    """);
db.ChangeTracker.Clear();

void CheckLegacy()
{
    if (!db.Users.Any(x => x.Id == user.Id && x.PhoneNumber == user.PhoneNumber) ||
        !db.DeliveryAddresses.Any(x => x.Id == address.Id && x.UserId == user.Id) ||
        !db.AccountSessions.Any(x => x.TokenHash == "test" && x.UserId == user.Id) ||
        !db.PhoneVerifications.Any(x => x.PhoneNumber == user.PhoneNumber && x.Provider == "test"))
        throw new Exception("Legacy data changed");
}

db.Database.Migrate("20261219180908_AddProductImage");
CheckLegacy();
db.Database.Migrate(current);
CheckLegacy();
if (db.DeliveryAddresses.Single(x => x.Id == address.Id).AddressDetails != null)
    throw new Exception("Legacy address details must be null");
if (db.Stores.Any() || db.Products.Any() || db.Database.HasPendingModelChanges())
    throw new Exception("Unexpected seed data or model drift");
Console.WriteLine("PASS migration, snapshot, empty catalog, auth and addresses");

const double lat = 35.1205261, lon = 33.9387919;
var district = catalog.Resolve(lat, lon)?.District.Id ?? throw new Exception("Test pin outside catalog");
Store Branch(string slug) => new()
{
    Name = slug, Slug = slug, PhoneNumber = "+12025550124", StreetAddress = "Test",
    DistrictId = district, Latitude = lat, Longitude = lon, IsPublished = true, IsActive = true
};
var a = Branch("test-a");
var b = Branch("test-b");
b.PausedUntilUtc = DateTimeOffset.UtcNow.AddHours(1);
var water = new Product { ImagePng = File.ReadAllBytes(Path.Combine(AppContext.BaseDirectory, "firma-a-19l.png")), Name = "Test", Brand = "Test", Category = "water", UnitVolumeMl = 500, PackCount = 6 };
var gas = new Product { Name = "Test", Brand = "Test", Category = "gas_cylinder", UnitWeightGrams = 10000, PackCount = 1 };
db.AddRange(a, b, water, gas);
foreach (var branch in new[] { a, b })
{
    db.AddRange(
        new StoreStaff { StoreId = branch.Id, UserId = user.Id, Role = branch == a ? "manager" : "courier", DisplayTitle = "Test", IsActive = true },
        new StoreServiceArea { StoreId = branch.Id, LocationId = district, IsActive = true },
        new StoreProduct { StoreId = branch.Id, ProductId = water.Id, Category = "water", PriceTry = branch == a ? 1.25m : 2m, IsForSale = true });
}
db.Add(new StoreProduct { StoreId = a.Id, ProductId = gas.Id, Category = "gas_cylinder", PriceTry = 1m });
db.SaveChanges();
db.ChangeTracker.Clear();
if (db.StoreProducts.Where(x => x.IsForSale).Select(x => x.PriceTry).Distinct().Count() != 2 ||
    db.StoreStaff.Where(x => x.UserId == user.Id).Select(x => x.Role).Distinct().Count() != 2 ||
    (from s in db.Stores join area in db.StoreServiceAreas on s.Id equals area.StoreId
     where s.IsPublished && s.IsActive && area.IsActive && area.LocationId == district select s.Id).Count() != 2)
    throw new Exception("Store isolation or paused store visibility failed");

db.Add(new StoreServiceArea { StoreId = a.Id, LocationId = Guid.NewGuid(), IsActive = true });
try { await db.SaveChangesAsync(); throw new Exception("Unknown location accepted"); }
catch (InvalidOperationException e) when (e.Message.Contains("service area")) { db.ChangeTracker.Clear(); }
var invalid = Branch("bad");
invalid.Latitude = 0;
db.Add(invalid);
try { db.SaveChanges(); throw new Exception("Invalid pin accepted"); }
catch (InvalidOperationException e) when (e.Message.Contains("locality")) { db.ChangeTracker.Clear(); }
Console.WriteLine("PASS location validation, paused store visibility, branch roles and prices");

void Reject(string state, string sql)
{
    using var command = new NpgsqlCommand(sql, (NpgsqlConnection)db.Database.GetDbConnection());
    try { command.ExecuteNonQuery(); }
    catch (PostgresException e) when (e.SqlState == state) { Console.WriteLine($"PASS {e.ConstraintName}"); return; }
    throw new Exception($"Expected {state} for {sql}");
}
db.Database.OpenConnection();
Reject("23505", "UPDATE stores SET slug = 'test-a'");
Reject("23505", "INSERT INTO store_staff SELECT * FROM store_staff");
Reject("23514", "UPDATE store_staff SET role = 'admin'");
Reject("23503", "UPDATE store_staff SET user_id = gen_random_uuid()");
Reject("23505", "INSERT INTO store_service_areas SELECT * FROM store_service_areas");
Reject("23505", "INSERT INTO store_products SELECT * FROM store_products");
Reject("23514", "UPDATE store_products SET price_try = 0");
Reject("23514", "UPDATE store_products SET price_try = 'NaN'");
Reject("23514", "UPDATE store_products SET is_for_sale = true");
Reject("23503", "UPDATE store_products SET category = 'gas_cylinder', is_for_sale = false");
Reject("23514", "UPDATE products SET image_png = decode('0000','hex')");
Reject("23514", "UPDATE products SET unit_volume_ml = NULL WHERE category = 'water'");
db.Database.ExecuteSqlRaw("""
    INSERT INTO store_working_hours (store_id, iso_weekday, start_minute, end_minute)
    SELECT id, 1, 480, 720 FROM stores UNION ALL SELECT id, 1, 720, 1440 FROM stores
    """);
Reject("23P01", "UPDATE store_working_hours SET start_minute = 710 WHERE start_minute = 720");
Reject("23514", "UPDATE store_working_hours SET end_minute = start_minute");
Reject("23514", "UPDATE store_working_hours SET iso_weekday = 8");
db.Database.CloseConnection();
await StoreHttpSmoke.RunAsync(db, connection.ConnectionString, a.Id, b.Id, address.Id, water.Id);
db.Database.Migrate("20261219183219_AddDeliveryAddressDetails");
CheckLegacy();
if (!db.Stores.Any() || !db.Products.Any()) throw new Exception("Catalog lost on order rollback");
db.Database.Migrate(current);
if (db.Orders.Any()) throw new Exception("Unexpected seed orders");
Console.WriteLine("PASS order migration down/up with existing catalog and account");
db.Database.Migrate(previous);
CheckLegacy();
db.Database.Migrate(current);
CheckLegacy();
Console.WriteLine("PASS down/up and legacy data");
