using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WaterDeliveryPlatform.Data.Migrations
{
    /// <inheritdoc />
    public partial class AddStoreCatalog : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AlterDatabase()
                .Annotation("Npgsql:PostgresExtension:btree_gist", ",,");

            migrationBuilder.CreateTable(
                name: "products",
                columns: table => new
                {
                    id = table.Column<Guid>(type: "uuid", nullable: false),
                    name = table.Column<string>(type: "character varying(160)", maxLength: 160, nullable: false),
                    brand = table.Column<string>(type: "character varying(100)", maxLength: 100, nullable: false),
                    category = table.Column<string>(type: "text", nullable: false),
                    unit_volume_ml = table.Column<int>(type: "integer", nullable: true),
                    unit_weight_grams = table.Column<int>(type: "integer", nullable: true),
                    pack_count = table.Column<int>(type: "integer", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_products", x => x.id);
                    table.UniqueConstraint("AK_products_id_category", x => new { x.id, x.category });
                    table.CheckConstraint("ck_products_name", "btrim(name) <> '' AND btrim(brand) <> ''");
                    table.CheckConstraint("ck_products_package", "pack_count > 0 AND (\n    (category = 'water' AND COALESCE(unit_volume_ml, 0) > 0 AND unit_weight_grams IS NULL)\n    OR (category = 'gas_cylinder' AND COALESCE(unit_weight_grams, 0) > 0 AND unit_volume_ml IS NULL)\n)");
                });

            migrationBuilder.CreateTable(
                name: "stores",
                columns: table => new
                {
                    id = table.Column<Guid>(type: "uuid", nullable: false),
                    name = table.Column<string>(type: "character varying(160)", maxLength: 160, nullable: false),
                    slug = table.Column<string>(type: "character varying(160)", maxLength: 160, nullable: false),
                    logo_url = table.Column<string>(type: "character varying(2048)", maxLength: 2048, nullable: true),
                    phone_number = table.Column<string>(type: "character varying(16)", maxLength: 16, nullable: false),
                    email = table.Column<string>(type: "character varying(254)", maxLength: 254, nullable: true),
                    street_address = table.Column<string>(type: "character varying(300)", maxLength: 300, nullable: false),
                    district_id = table.Column<Guid>(type: "uuid", nullable: false),
                    subdistrict_id = table.Column<Guid>(type: "uuid", nullable: true),
                    neighborhood_id = table.Column<Guid>(type: "uuid", nullable: true),
                    latitude = table.Column<double>(type: "double precision", nullable: false),
                    longitude = table.Column<double>(type: "double precision", nullable: false),
                    is_active = table.Column<bool>(type: "boolean", nullable: false),
                    is_published = table.Column<bool>(type: "boolean", nullable: false),
                    paused_until_utc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                    time_zone_id = table.Column<string>(type: "text", nullable: false),
                    created_at_utc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    updated_at_utc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_stores", x => x.id);
                    table.CheckConstraint("ck_stores_address", "btrim(street_address) <> '' AND latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180");
                    table.CheckConstraint("ck_stores_dates", "updated_at_utc >= created_at_utc");
                    table.CheckConstraint("ck_stores_identity", "btrim(name) <> '' AND slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'");
                    table.CheckConstraint("ck_stores_phone", "phone_number ~ '^[+][1-9][0-9]{1,14}$'");
                    table.CheckConstraint("ck_stores_timezone", "time_zone_id = 'Europe/Nicosia'");
                });

            migrationBuilder.CreateTable(
                name: "store_products",
                columns: table => new
                {
                    store_id = table.Column<Guid>(type: "uuid", nullable: false),
                    product_id = table.Column<Guid>(type: "uuid", nullable: false),
                    category = table.Column<string>(type: "text", nullable: false),
                    price_try = table.Column<decimal>(type: "numeric(12,2)", precision: 12, scale: 2, nullable: false),
                    is_for_sale = table.Column<bool>(type: "boolean", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_store_products", x => new { x.store_id, x.product_id });
                    table.CheckConstraint("ck_store_products_price", "price_try > 0 AND price_try <> 'NaN'::numeric");
                    table.CheckConstraint("ck_store_products_sale", "NOT is_for_sale OR category = 'water'");
                    table.ForeignKey(
                        name: "FK_store_products_products_product_id_category",
                        columns: x => new { x.product_id, x.category },
                        principalTable: "products",
                        principalColumns: new[] { "id", "category" },
                        onDelete: ReferentialAction.Restrict);
                    table.ForeignKey(
                        name: "FK_store_products_stores_store_id",
                        column: x => x.store_id,
                        principalTable: "stores",
                        principalColumn: "id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "store_service_areas",
                columns: table => new
                {
                    store_id = table.Column<Guid>(type: "uuid", nullable: false),
                    location_id = table.Column<Guid>(type: "uuid", nullable: false),
                    is_active = table.Column<bool>(type: "boolean", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_store_service_areas", x => new { x.store_id, x.location_id });
                    table.CheckConstraint("ck_area_location", "location_id <> '00000000-0000-0000-0000-000000000000'");
                    table.ForeignKey(
                        name: "FK_store_service_areas_stores_store_id",
                        column: x => x.store_id,
                        principalTable: "stores",
                        principalColumn: "id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "store_staff",
                columns: table => new
                {
                    store_id = table.Column<Guid>(type: "uuid", nullable: false),
                    user_id = table.Column<Guid>(type: "uuid", nullable: false),
                    role = table.Column<string>(type: "text", nullable: false),
                    display_title = table.Column<string>(type: "character varying(100)", maxLength: 100, nullable: false),
                    is_active = table.Column<bool>(type: "boolean", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_store_staff", x => new { x.store_id, x.user_id });
                    table.CheckConstraint("ck_store_staff_role", "role IN ('manager','operator','courier')");
                    table.CheckConstraint("ck_store_staff_title", "btrim(display_title) <> ''");
                    table.ForeignKey(
                        name: "FK_store_staff_stores_store_id",
                        column: x => x.store_id,
                        principalTable: "stores",
                        principalColumn: "id",
                        onDelete: ReferentialAction.Cascade);
                    table.ForeignKey(
                        name: "FK_store_staff_users_user_id",
                        column: x => x.user_id,
                        principalTable: "users",
                        principalColumn: "id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "store_working_hours",
                columns: table => new
                {
                    store_id = table.Column<Guid>(type: "uuid", nullable: false),
                    iso_weekday = table.Column<int>(type: "integer", nullable: false),
                    start_minute = table.Column<int>(type: "integer", nullable: false),
                    end_minute = table.Column<int>(type: "integer", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_store_working_hours", x => new { x.store_id, x.iso_weekday, x.start_minute });
                    table.CheckConstraint("ck_hours_interval", "iso_weekday BETWEEN 1 AND 7 AND start_minute >= 0 AND start_minute < end_minute AND end_minute <= 1440");
                    table.ForeignKey(
                        name: "FK_store_working_hours_stores_store_id",
                        column: x => x.store_id,
                        principalTable: "stores",
                        principalColumn: "id",
                        onDelete: ReferentialAction.Cascade);
                });

            // PostgreSQL serializes conflicting writes, including concurrent inserts.
            migrationBuilder.Sql("""
                ALTER TABLE store_working_hours ADD CONSTRAINT ex_store_hours_overlap
                EXCLUDE USING gist (
                    store_id WITH =,
                    iso_weekday WITH =,
                    int4range(start_minute, end_minute, '[)') WITH &&
                );
                """);

            migrationBuilder.CreateIndex(
                name: "IX_store_products_product_id_category",
                table: "store_products",
                columns: new[] { "product_id", "category" });

            migrationBuilder.CreateIndex(
                name: "IX_store_service_areas_location_id_store_id",
                table: "store_service_areas",
                columns: new[] { "location_id", "store_id" },
                filter: "is_active");

            migrationBuilder.CreateIndex(
                name: "IX_store_staff_user_id",
                table: "store_staff",
                column: "user_id");

            migrationBuilder.CreateIndex(
                name: "IX_stores_slug",
                table: "stores",
                column: "slug",
                unique: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "store_products");

            migrationBuilder.DropTable(
                name: "store_service_areas");

            migrationBuilder.DropTable(
                name: "store_staff");

            migrationBuilder.DropTable(
                name: "store_working_hours");

            migrationBuilder.DropTable(
                name: "products");

            migrationBuilder.DropTable(
                name: "stores");

            // btree_gist may already be shared by other tables.
        }
    }
}
