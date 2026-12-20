using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WaterDeliveryPlatform.Data.Migrations
{
    /// <inheritdoc />
    public partial class AddAddressLocalityFields : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<string>(
                name: "apartment",
                table: "delivery_addresses",
                type: "character varying(30)",
                maxLength: 30,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "building_number",
                table: "delivery_addresses",
                type: "character varying(30)",
                maxLength: 30,
                nullable: true);

            migrationBuilder.AddColumn<Guid>(
                name: "district_id",
                table: "delivery_addresses",
                type: "uuid",
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "district_name",
                table: "delivery_addresses",
                type: "character varying(100)",
                maxLength: 100,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "floor",
                table: "delivery_addresses",
                type: "character varying(30)",
                maxLength: 30,
                nullable: true);

            migrationBuilder.AddColumn<Guid>(
                name: "neighborhood_id",
                table: "delivery_addresses",
                type: "uuid",
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "neighborhood_name",
                table: "delivery_addresses",
                type: "character varying(100)",
                maxLength: 100,
                nullable: true);

            migrationBuilder.AddColumn<Guid>(
                name: "subdistrict_id",
                table: "delivery_addresses",
                type: "uuid",
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "subdistrict_name",
                table: "delivery_addresses",
                type: "character varying(100)",
                maxLength: 100,
                nullable: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "apartment",
                table: "delivery_addresses");

            migrationBuilder.DropColumn(
                name: "building_number",
                table: "delivery_addresses");

            migrationBuilder.DropColumn(
                name: "district_id",
                table: "delivery_addresses");

            migrationBuilder.DropColumn(
                name: "district_name",
                table: "delivery_addresses");

            migrationBuilder.DropColumn(
                name: "floor",
                table: "delivery_addresses");

            migrationBuilder.DropColumn(
                name: "neighborhood_id",
                table: "delivery_addresses");

            migrationBuilder.DropColumn(
                name: "neighborhood_name",
                table: "delivery_addresses");

            migrationBuilder.DropColumn(
                name: "subdistrict_id",
                table: "delivery_addresses");

            migrationBuilder.DropColumn(
                name: "subdistrict_name",
                table: "delivery_addresses");
        }
    }
}
