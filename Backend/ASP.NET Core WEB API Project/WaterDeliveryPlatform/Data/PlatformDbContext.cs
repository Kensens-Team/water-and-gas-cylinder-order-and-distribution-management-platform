using WaterDeliveryPlatform.Orders;
using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Locations;
using WaterDeliveryPlatform.Stores;

namespace WaterDeliveryPlatform.Data;

public sealed class PlatformDbContext(DbContextOptions<PlatformDbContext> options, LocationCatalog? catalog = null) : DbContext(options)
{
    public DbSet<PartnerCredential> PartnerCredentials => Set<PartnerCredential>();
    public DbSet<PartnerSession> PartnerSessions => Set<PartnerSession>();
    public DbSet<Order> Orders => Set<Order>();
    public DbSet<UserAccount> Users => Set<UserAccount>();

    public DbSet<PhoneVerification> PhoneVerifications => Set<PhoneVerification>();
    public DbSet<AccountSession> AccountSessions => Set<AccountSession>();
    public DbSet<DeliveryAddress> DeliveryAddresses => Set<DeliveryAddress>();

    public DbSet<Store> Stores => Set<Store>();
    public DbSet<StoreStaff> StoreStaff => Set<StoreStaff>();
    public DbSet<StoreServiceArea> StoreServiceAreas => Set<StoreServiceArea>();
    public DbSet<StoreWorkingHours> StoreWorkingHours => Set<StoreWorkingHours>();
    public DbSet<Product> Products => Set<Product>();
    public DbSet<StoreProduct> StoreProducts => Set<StoreProduct>();

    public override int SaveChanges(bool acceptAllChangesOnSuccess)
    {
        ValidateStores();
        return base.SaveChanges(acceptAllChangesOnSuccess);
    }

    public override Task<int> SaveChangesAsync(bool acceptAllChangesOnSuccess, CancellationToken cancellationToken = default)
    {
        ValidateStores();
        return base.SaveChangesAsync(acceptAllChangesOnSuccess, cancellationToken);
    }

    private void ValidateStores()
    {
        foreach (var entry in ChangeTracker.Entries())
        {
            if (entry.State is not (EntityState.Added or EntityState.Modified))
                continue;

            if (entry.Entity is StoreServiceArea area && (entry.State == EntityState.Added || area.IsActive) &&
                !(catalog ??= new LocationCatalog()).IsActiveLocation(area.LocationId))
                throw new InvalidOperationException("Unknown or inactive service area.");

            if (entry.Entity is Store store)
            {
                catalog ??= new LocationCatalog();
                if (!catalog.IsActiveLocation(store.DistrictId) ||
                    (store.SubdistrictId is Guid sub && !catalog.IsActiveLocation(sub)) ||
                    (store.NeighborhoodId is Guid neighborhood && !catalog.IsActiveLocation(neighborhood)) ||
                    !catalog.TryGetAddressLocality(store.DistrictId, store.SubdistrictId, store.NeighborhoodId,
                        store.Latitude, store.Longitude, out _, out _))
                    throw new InvalidOperationException("Invalid store locality or coordinates.");

                if (entry.State == EntityState.Modified)
                    store.UpdatedAtUtc = DateTimeOffset.UtcNow;
            }
        }
    }

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.ConfigureStores();
        modelBuilder.ConfigureOrders();
        WaterDeliveryPlatform.Workspace.WorkspaceModel.ConfigureWorkspace(modelBuilder);
        modelBuilder.Entity<PartnerCredential>(c =>
        {
            c.ToTable("partner_credentials", t => t.HasCheckConstraint("ck_partner_email",
                "email = lower(btrim(email)) AND position('@' in email) > 1"));
            c.HasKey(x => x.UserId);
            c.Property(x => x.UserId).HasColumnName("user_id").ValueGeneratedNever();
            c.Property(x => x.Email).HasColumnName("email").HasMaxLength(254);
            c.HasIndex(x => x.Email).IsUnique();
            c.Property(x => x.PasswordHash).HasColumnName("password_hash");
            c.Property(x => x.IsActive).HasColumnName("is_active");
            c.HasOne<UserAccount>().WithOne().HasForeignKey<PartnerCredential>(x => x.UserId);
        });
        modelBuilder.Entity<PartnerSession>(s =>
        {
            s.ToTable("partner_sessions");
            s.HasKey(x => x.TokenHash);
            s.Property(x => x.TokenHash).HasColumnName("token_hash").HasMaxLength(64);
            s.Property(x => x.UserId).HasColumnName("user_id");
            s.Property(x => x.ExpiresAtUtc).HasColumnName("expires_at_utc");
            s.HasOne<PartnerCredential>().WithMany().HasForeignKey(x => x.UserId);
        });
        modelBuilder.Entity<UserAccount>(user =>
        {
            user.ToTable("users", table => table.HasCheckConstraint(
                "ck_users_phone_e164", "phone_number ~ '^[+][1-9][0-9]{1,14}$'"));

            user.HasKey(x => x.Id);
            user.Property(x => x.Id).HasColumnName("id").ValueGeneratedNever();
            user.Property(x => x.PhoneNumber).HasColumnName("phone_number").HasMaxLength(16);
            user.Property(x => x.IsPartner).HasColumnName("is_partner").HasDefaultValue(false);
            user.ToTable(t => t.HasCheckConstraint("ck_users_identity_kind",
                "(is_partner AND phone_number IS NULL AND phone_verified_at_utc IS NULL) OR (NOT is_partner AND phone_number IS NOT NULL)"));
            user.HasIndex(x => x.PhoneNumber).IsUnique().HasDatabaseName("ux_users_phone_number");
            user.Property(x => x.PhoneVerifiedAtUtc).HasColumnName("phone_verified_at_utc");
            user.Property(x => x.FirstName).HasColumnName("first_name").HasMaxLength(100);
            user.Property(x => x.LastName).HasColumnName("last_name").HasMaxLength(100);
            user.Property(x => x.Email).HasColumnName("email").HasMaxLength(254);
            user.Property(x => x.CreatedAtUtc).HasColumnName("created_at_utc");
        });

        modelBuilder.Entity<PhoneVerification>(challenge =>
        {
            challenge.ToTable("phone_verifications");
            challenge.HasKey(x => x.PhoneNumber);
            challenge.HasIndex(x => x.Id).IsUnique();
            challenge.Property(x => x.PhoneNumber).HasColumnName("phone_number").HasMaxLength(16);
            challenge.Property(x => x.Id).HasColumnName("id");
            challenge.Property(x => x.Provider).HasColumnName("provider").HasMaxLength(32);
            challenge.Property(x => x.ProviderReference).HasColumnName("provider_reference").HasMaxLength(128);
            challenge.Property(x => x.ExpiresAtUtc).HasColumnName("expires_at_utc");
            challenge.Property(x => x.NextSendAtUtc).HasColumnName("next_send_at_utc");
            challenge.Property(x => x.ConsumedAtUtc).HasColumnName("consumed_at_utc");
            challenge.Property(x => x.Attempts).HasColumnName("attempts");
        });

        modelBuilder.Entity<AccountSession>(session =>
        {
            session.ToTable("account_sessions");
            session.HasKey(x => x.TokenHash);
            session.Property(x => x.TokenHash).HasColumnName("token_hash").HasMaxLength(64);
            session.Property(x => x.UserId).HasColumnName("user_id");
            session.Property(x => x.ExpiresAtUtc).HasColumnName("expires_at_utc");
            session.HasOne(x => x.User).WithMany().HasForeignKey(x => x.UserId);
            session.HasIndex(x => x.ExpiresAtUtc);
        });

        modelBuilder.Entity<DeliveryAddress>(address =>
        {
            address.ToTable("delivery_addresses", table =>
            {
                table.HasCheckConstraint("ck_delivery_addresses_latitude", "latitude BETWEEN -90 AND 90");
                table.HasCheckConstraint("ck_delivery_addresses_longitude", "longitude BETWEEN -180 AND 180");
            });
            address.HasKey(x => x.Id);
            address.Property(x => x.Id).HasColumnName("id").ValueGeneratedNever();
            address.Property(x => x.UserId).HasColumnName("user_id");
            address.Property(x => x.Name).HasColumnName("name").HasMaxLength(80).IsRequired();
            address.Property(x => x.StreetAddress).HasColumnName("street_address").HasMaxLength(300).IsRequired();
            address.Property(x => x.AddressDetails).HasColumnName("address_details").HasMaxLength(500);
            address.Property(x => x.DistrictId).HasColumnName("district_id");
            address.Property(x => x.DistrictName).HasColumnName("district_name").HasMaxLength(100);
            address.Property(x => x.SubdistrictId).HasColumnName("subdistrict_id");
            address.Property(x => x.SubdistrictName).HasColumnName("subdistrict_name").HasMaxLength(100);
            address.Property(x => x.NeighborhoodId).HasColumnName("neighborhood_id");
            address.Property(x => x.NeighborhoodName).HasColumnName("neighborhood_name").HasMaxLength(100);
            address.Property(x => x.BuildingNumber).HasColumnName("building_number").HasMaxLength(30);
            address.Property(x => x.Floor).HasColumnName("floor").HasMaxLength(30);
            address.Property(x => x.Apartment).HasColumnName("apartment").HasMaxLength(30);
            address.Property(x => x.Latitude).HasColumnName("latitude");
            address.Property(x => x.Longitude).HasColumnName("longitude");
            address.Property(x => x.CreatedAtUtc).HasColumnName("created_at_utc");
            address.HasOne<UserAccount>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            address.HasIndex(x => new { x.UserId, x.CreatedAtUtc });
        });
    }
}
