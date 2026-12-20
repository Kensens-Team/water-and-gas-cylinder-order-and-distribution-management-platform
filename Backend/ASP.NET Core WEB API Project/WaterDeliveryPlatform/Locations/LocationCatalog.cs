using System.Diagnostics.CodeAnalysis;
using System.Globalization;
using System.Text;
using System.Text.Json;

namespace WaterDeliveryPlatform.Locations;

public sealed class LocationCatalog
{
    private readonly Dictionary<Guid, LocationEntry> entries;
    private readonly List<Boundary> boundaries;
    private readonly HashSet<Guid> mappedIds;
    private static readonly StringComparer Turkish = StringComparer.Create(CultureInfo.GetCultureInfo("tr-TR"), true);

    public const string InvalidHierarchy = "INVALID_LOCATION_HIERARCHY";
    public const string OutsideServiceArea = "OUTSIDE_SERVICE_AREA";
    public const string LocationMismatch = "LOCATION_MISMATCH";

    public LocationCatalog()
    {
        var directory = Path.Combine(AppContext.BaseDirectory, "Data", "Locations");
        using var locations = JsonDocument.Parse(File.ReadAllBytes(Path.Combine(directory, "kktc-locations.json")));
        entries = new Dictionary<Guid, LocationEntry>();
        ReadEntries(locations.RootElement, "districts", null);
        ReadEntries(locations.RootElement, "subdistricts", "districtId");
        ReadEntries(locations.RootElement, "neighborhoods", "subdistrictId");

        using var geoJson = JsonDocument.Parse(File.ReadAllBytes(Path.Combine(directory, "kktc-boundaries.geojson")));
        boundaries = geoJson.RootElement.GetProperty("features").EnumerateArray()
            .Select(Boundary.FromFeature)
            .Where(boundary => IsActiveLocation(boundary.LocationId))
            .ToList();
        mappedIds = boundaries.Select(b => b.LocationId).ToHashSet();
    }

    public bool IsActiveLocation(Guid locationId)
    {
        if (!entries.TryGetValue(locationId, out var entry) || !entry.IsActive)
            return false;

        return entry.ParentId is null || IsActiveLocation(entry.ParentId.Value);
    }

    public string? ActiveName(Guid id) => IsActiveLocation(id) ? entries[id].Name : null;

    public sealed record Option(Guid Id, string Name, Guid? ParentId);

    public Option[] Districts() => Options(0, null);

    public Option[]? Subdistricts(Guid districtId) =>
        ActiveAtLevel(districtId, 0) ? Options(1, districtId) : null;

    public Option[]? Neighborhoods(Guid subdistrictId) =>
        ActiveAtLevel(subdistrictId, 1) ? Options(2, subdistrictId) : null;

    private Option[] Options(int level, Guid? parentId) => entries.Values
        .Where(e => e.Level == level && e.ParentId == parentId && IsActiveLocation(e.Id))
        .OrderBy(e => e.Name, Turkish).ThenBy(e => e.Id)
        .Select(e => new Option(e.Id, e.Name, e.ParentId))
        .ToArray();

    private bool ActiveAtLevel(Guid id, int level) =>
        entries.TryGetValue(id, out var entry) && entry.Level == level && IsActiveLocation(id);

    public object Search(string query, Guid? districtId, int limit)
    {
        var normalized = Normalize(query);
        var selected = entries.Values
            .Where(entry => entry.IsActive &&
                (districtId is null || entry.DistrictId == districtId) &&
                (normalized.Length == 0 || Normalize(entry.Name).Contains(normalized, StringComparison.Ordinal)))
            .OrderBy(entry => entry.Level)
            .ThenBy(entry => entry.Name, Turkish)
            .Take(limit)
            .Select(ToResult)
            .ToArray();
        return new { items = selected };
    }

    public ResolvedLocation? Resolve(double latitude, double longitude)
    {
        var matches = boundaries.Where(boundary => boundary.Contains(longitude, latitude))
            .Select(boundary => entries[boundary.LocationId])
            .OrderByDescending(entry => entry.Level)
            .ToArray();
        var district = matches.FirstOrDefault(entry => entry.Level == 0);
        if (district is null)
        {
            return null;
        }

        var subdistrict = matches.FirstOrDefault(entry => entry.Level == 1 && entry.DistrictId == district.Id);
        var neighborhood = matches.FirstOrDefault(entry => entry.Level == 2 && entry.DistrictId == district.Id &&
            (subdistrict is null || entry.ParentId == subdistrict.Id));
        // A neighborhood polygon also identifies its parent, even without a separate region polygon.
        if (subdistrict is null && neighborhood?.ParentId is Guid parent && !mappedIds.Contains(parent))
            subdistrict = entries[parent];

        return new ResolvedLocation(ToResult(district),
            subdistrict is null ? null : ToResult(subdistrict),
            neighborhood is null ? null : ToResult(neighborhood));
    }

    public bool TryGetAddressLocality(Guid? districtId, Guid? subdistrictId, Guid? neighborhoodId,
        double latitude, double longitude, [NotNullWhen(true)] out ResolvedLocation? locality,
        [NotNullWhen(false)] out string? error)
    {
        locality = null;
        error = InvalidHierarchy;
        if (neighborhoodId is Guid neighborhood)
        {
            if (!ActiveAtLevel(neighborhood, 2)) return false;
            subdistrictId ??= entries[neighborhood].ParentId;
            if (entries[neighborhood].ParentId != subdistrictId) return false;
        }
        if (districtId is Guid district && !ActiveAtLevel(district, 0)) return false;
        if (subdistrictId is Guid region &&
            (!ActiveAtLevel(region, 1) || (districtId.HasValue && entries[region].ParentId != districtId)))
            return false;

        var pin = Resolve(latitude, longitude);
        if (pin is null)
        {
            error = OutsideServiceArea;
            return false;
        }

        // Old addresses may only have coordinates. A known polygon always takes precedence.
        error = LocationMismatch;
        if ((districtId.HasValue && districtId != pin.District.Id) ||
            (subdistrictId is Guid sub && entries[sub].DistrictId != pin.District.Id) ||
            Conflicts(subdistrictId, pin.Subdistrict) || Conflicts(neighborhoodId, pin.Neighborhood))
            return false;

        locality = new ResolvedLocation(pin.District,
            subdistrictId is Guid selectedRegion ? ToResult(entries[selectedRegion]) : pin.Subdistrict,
            neighborhoodId is Guid selectedNeighborhood ? ToResult(entries[selectedNeighborhood]) : pin.Neighborhood);
        error = null;
        return true;
    }

    private bool Conflicts(Guid? selected, LocationResult? resolved) =>
        selected is Guid id && (resolved is not null ? resolved.Id != id : mappedIds.Contains(id));

    private void ReadEntries(JsonElement root, string arrayName, string? parentProperty)
    {
        foreach (var item in root.GetProperty(arrayName).EnumerateArray())
        {
            var id = item.GetProperty("id").GetGuid();
            Guid? parentId = parentProperty is null ? null : item.GetProperty(parentProperty).GetGuid();
            var districtId = arrayName switch
            {
                "districts" => id,
                "subdistricts" => parentId!.Value,
                _ => entries[parentId!.Value].DistrictId
            };
            var hasCoordinate = item.TryGetProperty("coordinate", out var coordinate) &&
                coordinate.ValueKind == JsonValueKind.Object;
            entries.Add(id, new LocationEntry(id, item.GetProperty("nameTr").GetString()!,
                item.GetProperty("code").GetString()!, arrayName switch
                {
                    "districts" => 0,
                    "subdistricts" => 1,
                    _ => 2
                }, parentId, districtId, item.GetProperty("isActive").GetBoolean(),
                hasCoordinate && coordinate.TryGetProperty("latitude", out var lat) ? lat.GetDouble() : null,
                hasCoordinate && coordinate.TryGetProperty("longitude", out var lon) ? lon.GetDouble() : null));
        }
    }

    private LocationResult ToResult(LocationEntry entry) => new(entry.Id, entry.Code, entry.Name,
        entry.Level switch { 0 => "district", 1 => "subdistrict", _ => "neighborhood" },
        entry.DistrictId, entry.ParentId, entry.Latitude, entry.Longitude);

    private static string Normalize(string value)
    {
        var normalized = value.Trim().ToLower(CultureInfo.GetCultureInfo("tr-TR")).Normalize(NormalizationForm.FormD);
        return string.Concat(normalized.Where(character => CharUnicodeInfo.GetUnicodeCategory(character) != UnicodeCategory.NonSpacingMark));
    }

    private sealed record LocationEntry(Guid Id, string Name, string Code, int Level, Guid? ParentId,
        Guid DistrictId, bool IsActive, double? Latitude, double? Longitude);

    public sealed record LocationResult(Guid Id, string Code, string Name, string Level, Guid DistrictId,
        Guid? ParentId, double? Latitude, double? Longitude);

    public sealed record ResolvedLocation(LocationResult District, LocationResult? Subdistrict,
        LocationResult? Neighborhood);

    private sealed record Boundary(Guid LocationId, JsonElement Geometry)
    {
        public static Boundary FromFeature(JsonElement feature) =>
            new(feature.GetProperty("properties").GetProperty("locationId").GetGuid(), feature.GetProperty("geometry").Clone());

        public bool Contains(double longitude, double latitude)
        {
            var type = Geometry.GetProperty("type").GetString();
            var coordinates = Geometry.GetProperty("coordinates");
            return type switch
            {
                "Polygon" => ContainsPolygon(coordinates, longitude, latitude),
                "MultiPolygon" => coordinates.EnumerateArray().Any(polygon => ContainsPolygon(polygon, longitude, latitude)),
                _ => false
            };
        }

        private static bool ContainsPolygon(JsonElement rings, double longitude, double latitude)
        {
            var ringArray = rings.EnumerateArray().ToArray();
            return ringArray.Length > 0 && IsInsideRing(ringArray[0], longitude, latitude) &&
                !ringArray.Skip(1).Any(ring => IsInsideRing(ring, longitude, latitude));
        }

        private static bool IsInsideRing(JsonElement ring, double longitude, double latitude)
        {
            var points = ring.EnumerateArray().Select(point => (X: point[0].GetDouble(), Y: point[1].GetDouble())).ToArray();
            var inside = false;
            for (var index = 0; index < points.Length; index++)
            {
                var previous = points[(index + points.Length - 1) % points.Length];
                var current = points[index];
                if ((current.Y > latitude) != (previous.Y > latitude) &&
                    longitude < (previous.X - current.X) * (latitude - current.Y) / (previous.Y - current.Y) + current.X)
                {
                    inside = !inside;
                }
            }
            return inside;
        }
    }
}
