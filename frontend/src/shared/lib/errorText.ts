import { ApiError } from '../api/client';
import { SessionError } from '../session/session';

export interface ErrorText {
  tone: 'error' | 'warning';
  title: string;
  text: string;
  requestId?: string | undefined;
}

/** Our own words for each code. Texts of the server are never shown, and an unknown code is only "unexpected". */
export function errorText(error: unknown): ErrorText {
  if (error instanceof SessionError) {
    switch (error.reason) {
      case 'changed':
        return {
          tone: 'warning',
          title: 'Phiên đăng nhập đã thay đổi',
          text: 'Yêu cầu chưa được gửi. Hãy xem lại rồi thử lại.',
        };
      case 'busy':
        return {
          tone: 'warning',
          title: 'Một tab khác đang xử lý',
          text: 'Yêu cầu chưa được gửi. Hãy chờ một chút rồi thử lại.',
        };
      case 'no-token':
        return {
          tone: 'error',
          title: 'Trình duyệt đang chặn cookie',
          text: 'CUN cần cookie để đăng nhập an toàn. Hãy cho phép cookie của trang này rồi tải lại.',
        };
      case 'unsupported':
        return UNSUPPORTED;
    }
  }
  if (error instanceof ApiError) {
    if (error.kind === 'unreachable') {
      return {
        tone: 'error',
        title: 'Không kết nối được',
        text: 'Hãy kiểm tra mạng rồi thử lại.',
      };
    }
    switch (error.code) {
      case 'INVALID_CREDENTIALS':
        return {
          tone: 'error',
          title: 'Không đăng nhập được',
          text: 'Email hoặc mật khẩu không đúng.',
        };
      case 'ACCOUNT_LOCKED':
        return { tone: 'error', title: 'Không đăng nhập được', text: 'Tài khoản đang bị khoá.' };
      case 'RATE_LIMITED':
        return {
          tone: 'warning',
          title: 'Bạn đã thử nhiều lần',
          text: `Hãy thử lại sau ${waitingTime(error.retryAfter)}.`,
        };
      case 'ADDRESS_LIMIT_REACHED':
        return {
          tone: 'warning',
          title: 'Đã đủ 20 địa chỉ',
          text: 'Địa chỉ mới chưa được lưu. Hãy xoá một địa chỉ cũ rồi thử lại.',
        };
      case 'UNAUTHENTICATED':
        return {
          tone: 'warning',
          title: 'Phiên đăng nhập đã hết hạn',
          text: 'Hãy đăng nhập lại.',
        };
    }
    return { ...UNEXPECTED, requestId: error.requestId };
  }
  return UNEXPECTED;
}

export const UNSUPPORTED: ErrorText = {
  tone: 'error',
  title: 'Trình duyệt chưa hỗ trợ',
  text: 'Trình duyệt hoặc địa chỉ này không cho phép đăng nhập an toàn giữa nhiều tab. Hãy mở CUN qua HTTPS bằng bản mới của Chrome, Edge, Firefox hoặc Safari.',
};

const UNEXPECTED: ErrorText = { tone: 'error', title: 'Có lỗi xảy ra', text: 'Hãy thử lại.' };

function waitingTime(seconds: number | undefined) {
  if (seconds === undefined) return 'ít phút';
  return `${Math.max(1, Math.ceil(seconds / 60)).toString()} phút`;
}
