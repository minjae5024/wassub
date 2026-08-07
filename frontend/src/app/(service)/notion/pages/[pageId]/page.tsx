import { NotionPageDetail } from "@/features/notion/components/NotionPageDetail";

export default async function NotionPage({ params }: { params: Promise<{ pageId: string }> }) {
  const { pageId } = await params;
  return <NotionPageDetail pageId={pageId} />;
}
