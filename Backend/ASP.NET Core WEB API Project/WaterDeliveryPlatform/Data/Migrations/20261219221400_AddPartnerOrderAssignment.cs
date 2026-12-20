using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WaterDeliveryPlatform.Data.Migrations
{
    /// <inheritdoc />
    public partial class AddPartnerOrderAssignment : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<Guid>(
                name: "assignment_id",
                table: "orders",
                type: "uuid",
                nullable: true);

            migrationBuilder.AddColumn<Guid>(
                name: "courier_user_id",
                table: "orders",
                type: "uuid",
                nullable: true);

            migrationBuilder.CreateIndex(
                name: "IX_orders_store_id_courier_user_id_order_number",
                table: "orders",
                columns: new[] { "store_id", "courier_user_id", "order_number" });

            migrationBuilder.CreateIndex(
                name: "IX_orders_store_id_order_number",
                table: "orders",
                columns: new[] { "store_id", "order_number" });

            migrationBuilder.AddCheckConstraint(
                name: "ck_orders_assignment",
                table: "orders",
                sql: "(courier_user_id IS NULL) = (assignment_id IS NULL)");

            migrationBuilder.AddForeignKey(
                name: "FK_orders_store_staff_store_id_courier_user_id",
                table: "orders",
                columns: new[] { "store_id", "courier_user_id" },
                principalTable: "store_staff",
                principalColumns: new[] { "store_id", "user_id" },
                onDelete: ReferentialAction.Restrict);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropForeignKey(
                name: "FK_orders_store_staff_store_id_courier_user_id",
                table: "orders");

            migrationBuilder.DropIndex(
                name: "IX_orders_store_id_courier_user_id_order_number",
                table: "orders");

            migrationBuilder.DropIndex(
                name: "IX_orders_store_id_order_number",
                table: "orders");

            migrationBuilder.DropCheckConstraint(
                name: "ck_orders_assignment",
                table: "orders");

            migrationBuilder.DropColumn(
                name: "assignment_id",
                table: "orders");

            migrationBuilder.DropColumn(
                name: "courier_user_id",
                table: "orders");
        }
    }
}
