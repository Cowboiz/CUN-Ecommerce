/** Shown when a page fails while rendering. The cause is not shown, because it can contain private data. */
export function ErrorPage() {
  return (
    <>
      <title>Đã xảy ra lỗi · CUN</title>
      <h1 className="text-h1">Đã xảy ra lỗi</h1>
      <p className="mt-2 text-text-muted">Trang này không hiển thị được. Hãy tải lại trang.</p>
      {/* A full page load, not a router link: it also resets the broken state. */}
      <a href="/" className="mt-4 inline-flex min-h-touch items-center font-medium underline">
        Về trang chủ
      </a>
    </>
  );
}
