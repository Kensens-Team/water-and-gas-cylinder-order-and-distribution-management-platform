function Van() {
  return (
    <div className="van" aria-hidden="true">
      <span
        style={{
          inset: "81.87% 5.83% 6.88% 5.83%",
          backgroundImage: "url(/GroundShadow.svg)",
        }}
      />
      <span
        style={{
          inset: "55% 12.5% 23.12% 9.17%",
          backgroundImage: "url(/TruckUnderbody.svg)",
        }}
      />
      <span
        style={{
          inset: "31.87% 76.25% 41.25% 12.5%",
          backgroundImage: "url(/RearWaterJug.svg)",
        }}
      />
      <span
        style={{
          inset: "31.87% 61.67% 41.25% 27.08%",
          backgroundImage: "url(/RearWaterJug.svg)",
        }}
      />
      <span
        style={{
          inset: "31.87% 47.08% 41.25% 41.67%",
          backgroundImage: "url(/RearWaterJug.svg)",
        }}
      />
      <span
        style={{
          inset: "54.37% 42.5% 26.25% 9.17%",
          backgroundImage: "url(/BedSide.svg)",
        }}
      />
      <span
        style={{
          inset: "30% 7.08% 24.38% 57.92%",
          backgroundImage: "url(/Cab.svg)",
        }}
      />
      <span
        style={{
          inset: "64.38% 68.75% 13.13% 16.25%",
          backgroundImage: "url(/RearWheel.svg)",
        }}
      />
      <span
        style={{
          inset: "64.38% 15.42% 13.13% 69.58%",
          backgroundImage: "url(/RearWheel.svg)",
        }}
      />
    </div>
  );
}
export function Banner({
  title,
  subtitle,
}: {
  title: string;
  subtitle: string;
}) {
  return (
    <div className="banner">
      <strong>{title}</strong>
      <span>{subtitle}</span>
      <Van />
    </div>
  );
}
