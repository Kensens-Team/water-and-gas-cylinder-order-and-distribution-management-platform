"""Generate SQL for the six existing GRAD demo products. Pipe to psql -v ON_ERROR_STOP=1."""
from pathlib import Path
from base64 import b64encode

root = Path(__file__).parent
rows = []
for branch in ("a", "b"):
    for size, volume, count in (("19l", 19000, 1), ("1l", 1000, 6), ("500ml", 500, 24)):
        png = (root / f"firma-{branch}-{size}.png").read_bytes()
        encoded = b64encode(png).decode("ascii")
        rows.append(f"('firma-{branch}', 'Firma {branch.upper()}', {volume}, {count}, decode('{encoded}', 'base64'))")

print("""
BEGIN;
SET LOCAL lock_timeout = '3s';
CREATE TEMP TABLE demo_images (
    slug text, brand text, volume integer, qty integer, png bytea,
    PRIMARY KEY (slug, volume, qty)
) ON COMMIT DROP;
INSERT INTO demo_images VALUES
""")
print(",\n".join(rows) + ";")
print("""
DO $$
DECLARE
    matched integer;
BEGIN
    UPDATE products p SET image_png = d.png
    FROM demo_images d
    JOIN stores s ON s.slug = d.slug
    JOIN store_products sp ON sp.store_id = s.id
    WHERE p.id = sp.product_id AND p.brand = d.brand AND p.category = 'water'
      AND p.unit_volume_ml = d.volume AND p.pack_count = d.qty
      AND (p.image_png IS NULL OR p.image_png = d.png)
      AND NOT EXISTS (SELECT 1 FROM store_products other
                      WHERE other.product_id = p.id AND other.store_id <> s.id);
    GET DIAGNOSTICS matched = ROW_COUNT;
    IF matched <> 6 OR EXISTS (
        SELECT FROM demo_images d WHERE NOT EXISTS (
            SELECT FROM products p JOIN store_products sp ON sp.product_id = p.id
            JOIN stores s ON s.id = sp.store_id
            WHERE s.slug = d.slug AND p.brand = d.brand AND p.unit_volume_ml = d.volume
              AND p.pack_count = d.qty AND p.image_png = d.png
        )
    ) THEN
        RAISE EXCEPTION 'Expected six distinct demo products with no conflicting images';
    END IF;
END $$;
COMMIT;
""")
