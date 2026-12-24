// Các kiểu dữ liệu này khớp với ClientMessage và ServerMessage ở backend.

export interface Playback {
  videoId: string;
  /** Tăng mỗi khi đổi video. */
  seq: number;
  /** Vị trí (giây) đúng tại thời điểm updatedAt. */
  position: number;
  playing: boolean;
  /** Epoch millis theo đồng hồ server. */
  updatedAt: number;
}

export interface Member {
  id: string;
  seat: string;
  nickname: string;
  host: boolean;
  connected: boolean;
}

export interface QueueItem {
  id: string;
  videoId: string;
  addedBy: string;
  /** Id của những thành viên đã vote. Server đã xếp sẵn theo thứ tự phát. */
  voters: string[];
}

export interface ChatEntry {
  id: string;
  memberId: string;
  seat: string;
  nickname: string;
  text: string;
  sentAt: number;
}

export interface Reaction {
  id: number;
  memberId: string;
  emoji: string;
}

export type ClientMessage =
  | {
      type: 'join';
      code: string;
      nickname: string;
      memberToken?: string;
      hostToken?: string;
      browserId: string;
      accessToken?: string;
    }
  | { type: 'ping'; clientTime: number }
  | { type: 'play' | 'pause' | 'next' | 'ended'; seq: number }
  | { type: 'seek'; seq: number; position: number }
  | { type: 'queueAdd'; url: string }
  | { type: 'playNow'; seq: number; url: string }
  | { type: 'videoFailed'; seq: number }
  | { type: 'queueAddUpload'; uploadId: string }
  | { type: 'queueRemove'; id: string }
  | { type: 'vote'; id: string; up: boolean }
  | { type: 'chat'; text: string }
  | { type: 'reaction'; emoji: string }
  | { type: 'setLock'; locked: boolean }
  | { type: 'setWatchOnly'; watchOnly: boolean }
  | { type: 'kick'; memberId: string }
  | { type: 'leave' | 'callToken' };

export interface CallAccess {
  url: string;
  token: string;
}

export interface WelcomeMessage {
  type: 'welcome';
  memberId: string;
  memberToken: string;
  roomName: string;
  serverTime: number;
  playback: Playback;
  members: Member[];
  queue: QueueItem[];
  locked: boolean;
  watchOnly: boolean;
  chat: ChatEntry[];
}

export type ServerMessage =
  | WelcomeMessage
  | { type: 'pong'; clientTime: number; serverTime: number }
  | { type: 'playback'; playback: Playback }
  | { type: 'members'; members: Member[] }
  | { type: 'queue'; queue: QueueItem[] }
  | { type: 'lock'; locked: boolean }
  | { type: 'watchOnly'; watchOnly: boolean }
  | { type: 'videoFailures'; seq: number; memberIds: string[] }
  | { type: 'chat'; entry: ChatEntry }
  | { type: 'reaction'; memberId: string; emoji: string }
  | ({ type: 'callToken' } & CallAccess)
  | { type: 'error'; code: string; message: string; fatal: boolean };

export const REACTIONS = [
  { emoji: '❤️', label: 'Thích' },
  { emoji: '😂', label: 'Cười' },
  { emoji: '😮', label: 'Ngạc nhiên' },
  { emoji: '👏', label: 'Vỗ tay' },
  { emoji: '🔥', label: 'Cháy' },
];
