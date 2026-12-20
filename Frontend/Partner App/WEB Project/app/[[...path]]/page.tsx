import Panel from "../panel";
export default async function Page({
  params,
}: {
  params: Promise<{ path?: string[] }>;
}) {
  const { path = [] } = await params;
  return (
    <Panel
      configured={
        !!process.env.GRAD_DEV_KEY &&
        process.env.GRAD_API_BASE_URL?.replace(/\/$/, "") ===
          "https://grad.chatvit.app"
      }
      path={path}
      key={path.join("/")}
    />
  );
}
