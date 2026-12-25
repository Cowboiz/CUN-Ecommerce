import { Link } from 'react-router';

export function NotFoundPage() {
  return (
    <>
      <title>Không tìm thấy trang · CUN</title>
      <h1 className="text-h1">Không tìm thấy trang</h1>
      <p className="mt-2 text-text-muted">Địa chỉ này không tồn tại hoặc đã được đổi.</p>
      <Link to="/" className="mt-4 inline-flex min-h-touch items-center font-medium underline">
        Về trang chủ
      </Link>
    </>
  );
}
