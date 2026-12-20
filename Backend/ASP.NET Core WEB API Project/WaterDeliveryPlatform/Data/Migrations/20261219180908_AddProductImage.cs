using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WaterDeliveryPlatform.Data.Migrations
{
    /// <inheritdoc />
    public partial class AddProductImage : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<byte[]>(
                name: "image_png",
                table: "products",
                type: "bytea",
                nullable: true);

            migrationBuilder.AddCheckConstraint(
                name: "ck_products_image_png",
                table: "products",
                sql: "octet_length(image_png) BETWEEN 24 AND 131072 AND substring(image_png from 1 for 8) = decode('89504e470d0a1a0a', 'hex')");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropCheckConstraint(
                name: "ck_products_image_png",
                table: "products");

            migrationBuilder.DropColumn(
                name: "image_png",
                table: "products");
        }
    }
}
