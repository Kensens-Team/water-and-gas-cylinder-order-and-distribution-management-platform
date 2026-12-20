using Microsoft.EntityFrameworkCore;
using WaterDeliveryPlatform.Accounts;
using WaterDeliveryPlatform.Stores;

namespace WaterDeliveryPlatform.Data;

internal static class StoreModel
{
    internal static void ConfigureStores(this ModelBuilder model)
    {
        model.HasPostgresExtension("btree_gist");
        model.Entity<Store>(s =>
        {
            s.ToTable("stores", t =>
            {
                t.HasCheckConstraint("ck_stores_identity", "btrim(name) <> '' AND slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'");
                t.HasCheckConstraint("ck_stores_phone", "phone_number ~ '^[+][1-9][0-9]{1,14}$'");
                t.HasCheckConstraint("ck_stores_address", "btrim(street_address) <> '' AND latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180");
                t.HasCheckConstraint("ck_stores_timezone", "time_zone_id = 'Europe/Nicosia'");
                t.HasCheckConstraint("ck_stores_dates", "updated_at_utc >= created_at_utc");
            });
            s.HasKey(x => x.Id);
            s.Property(x => x.Id).HasColumnName("id").ValueGeneratedNever();
            s.Property(x => x.Name).HasColumnName("name").HasMaxLength(160);
            s.Property(x => x.Slug).HasColumnName("slug").HasMaxLength(160);
            s.HasIndex(x => x.Slug).IsUnique();
            s.Property(x => x.LogoUrl).HasColumnName("logo_url").HasMaxLength(2048);
            s.Property(x => x.PhoneNumber).HasColumnName("phone_number").HasMaxLength(16);
            s.Property(x => x.Email).HasColumnName("email").HasMaxLength(254);
            s.Property(x => x.StreetAddress).HasColumnName("street_address").HasMaxLength(300);
            s.Property(x => x.DistrictId).HasColumnName("district_id");
            s.Property(x => x.SubdistrictId).HasColumnName("subdistrict_id");
            s.Property(x => x.NeighborhoodId).HasColumnName("neighborhood_id");
            s.Property(x => x.Latitude).HasColumnName("latitude");
            s.Property(x => x.Longitude).HasColumnName("longitude");
            s.Property(x => x.IsActive).HasColumnName("is_active");
            s.Property(x => x.IsPublished).HasColumnName("is_published");
            s.Property(x => x.TimeZoneId).HasColumnName("time_zone_id");
            s.Property(x => x.PausedUntilUtc).HasColumnName("paused_until_utc");
            s.Property(x => x.CreatedAtUtc).HasColumnName("created_at_utc");
            s.Property(x => x.UpdatedAtUtc).HasColumnName("updated_at_utc");
        });

        model.Entity<StoreStaff>(s =>
        {
            s.ToTable("store_staff", t =>
            {
                t.HasCheckConstraint("ck_store_staff_role", "role IN ('manager','operator','courier')");
                t.HasCheckConstraint("ck_store_staff_title", "btrim(display_title) <> ''");
            });
            s.HasKey(x => new { x.StoreId, x.UserId });
            s.Property(x => x.StoreId).HasColumnName("store_id");
            s.Property(x => x.UserId).HasColumnName("user_id");
            s.Property(x => x.Role).HasColumnName("role");
            s.Property(x => x.DisplayTitle).HasColumnName("display_title").HasMaxLength(100);
            s.Property(x => x.IsActive).HasColumnName("is_active");
            s.HasOne<Store>().WithMany().HasForeignKey(x => x.StoreId);
            s.HasOne<UserAccount>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
        });

        model.Entity<StoreServiceArea>(a =>
        {
            a.ToTable("store_service_areas", t => t.HasCheckConstraint("ck_area_location",
                "location_id <> '00000000-0000-0000-0000-000000000000'"));
            a.HasKey(x => new { x.StoreId, x.LocationId });
            a.Property(x => x.StoreId).HasColumnName("store_id");
            a.Property(x => x.LocationId).HasColumnName("location_id");
            a.Property(x => x.IsActive).HasColumnName("is_active");
            a.HasOne<Store>().WithMany().HasForeignKey(x => x.StoreId);
            a.HasIndex(x => new { x.LocationId, x.StoreId }).HasFilter("is_active");
        });

        model.Entity<StoreWorkingHours>(h =>
        {
            h.ToTable("store_working_hours", t => t.HasCheckConstraint("ck_hours_interval",
                "iso_weekday BETWEEN 1 AND 7 AND start_minute >= 0 AND start_minute < end_minute AND end_minute <= 1440"));
            h.HasKey(x => new { x.StoreId, x.IsoWeekday, x.StartMinute });
            h.Property(x => x.StoreId).HasColumnName("store_id");
            h.Property(x => x.IsoWeekday).HasColumnName("iso_weekday");
            h.Property(x => x.StartMinute).HasColumnName("start_minute");
            h.Property(x => x.EndMinute).HasColumnName("end_minute");
            h.HasOne<Store>().WithMany().HasForeignKey(x => x.StoreId);
        });

        model.Entity<Product>(p =>
        {
            p.ToTable("products", t =>
            {
                t.HasCheckConstraint("ck_products_image_png",
                    "octet_length(image_png) BETWEEN 24 AND 131072 AND substring(image_png from 1 for 8) = decode('89504e470d0a1a0a', 'hex')");
                t.HasCheckConstraint("ck_products_name", "btrim(name) <> '' AND btrim(brand) <> ''");
                t.HasCheckConstraint("ck_products_package", """
                    pack_count > 0 AND (
                        (category = 'water' AND COALESCE(unit_volume_ml, 0) > 0 AND unit_weight_grams IS NULL)
                        OR (category = 'gas_cylinder' AND COALESCE(unit_weight_grams, 0) > 0 AND unit_volume_ml IS NULL)
                    )
                    """);
            });
            p.HasKey(x => x.Id);
            p.Property(x => x.Id).HasColumnName("id").ValueGeneratedNever();
            p.Property(x => x.Name).HasColumnName("name").HasMaxLength(160);
            p.Property(x => x.Brand).HasColumnName("brand").HasMaxLength(100);
            p.Property(x => x.Category).HasColumnName("category");
            p.Property(x => x.ImagePng).HasColumnName("image_png");
            p.Property(x => x.UnitVolumeMl).HasColumnName("unit_volume_ml");
            p.Property(x => x.UnitWeightGrams).HasColumnName("unit_weight_grams");
            p.Property(x => x.PackCount).HasColumnName("pack_count");
        });

        model.Entity<StoreProduct>(p =>
        {
            p.ToTable("store_products", t =>
            {
                t.HasCheckConstraint("ck_store_products_price", "price_try > 0 AND price_try <> 'NaN'::numeric");
                t.HasCheckConstraint("ck_store_products_sale", "NOT is_for_sale OR category = 'water'");
            });
            p.HasKey(x => new { x.StoreId, x.ProductId });
            p.Property(x => x.StoreId).HasColumnName("store_id");
            p.Property(x => x.ProductId).HasColumnName("product_id");
            p.Property(x => x.Category).HasColumnName("category");
            p.Property(x => x.PriceTry).HasColumnName("price_try").HasPrecision(12, 2);
            p.Property(x => x.IsForSale).HasColumnName("is_for_sale");
            p.HasOne<Store>().WithMany().HasForeignKey(x => x.StoreId);
            p.HasOne<Product>().WithMany().HasForeignKey(x => new { x.ProductId, x.Category })
                .HasPrincipalKey(x => new { x.Id, x.Category }).OnDelete(DeleteBehavior.Restrict);
        });
    }
}
