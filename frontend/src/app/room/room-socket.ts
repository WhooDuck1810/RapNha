import { Injectable, OnDestroy, computed, inject, signal } from '@angular/core';
import { Auth } from '../account/auth';
import {
  CallAccess,
  ChatEntry,
  ClientMessage,
  Member,
  Playback,
  QueueItem,
  Reaction,
  ServerMessage,
  WelcomeMessage,
} from './room.models';
import { RoomStorage } from './room-storage';
import { ServerClock } from './sync/server-clock';

export type ConnectionStatus = 'idle' | 'connecting' | 'joined' | 'reconnecting' | 'closed';

const FIRST_PINGS = 5;
const FIRST_PING_INTERVAL_MS = 200;
const PING_INTERVAL_MS = 10_000;
const MAX_RETRY_DELAY_MS = 10_000;
const MAX_CHAT_ENTRIES = 200;
const REACTION_LIFETIME_MS = 1_800;
const NOTICE_LIFETIME_MS = 5_000;
const CALL_TOKEN_TIMEOUT_MS = 8_000;

/** Kết nối WebSocket của một phòng và bản sao trạng thái do server gửi xuống. */
@Injectable()
export class RoomSocket implements OnDestroy {
  private readonly storage = inject(RoomStorage);
  private readonly auth = inject(Auth);

  readonly clock = new ServerClock();

  readonly status = signal<ConnectionStatus>('idle');
  /** Lý do kết nối bị đóng hẳn, ví dụ phòng đầy. */
  readonly closedReason = signal('');
  /** Lỗi tạm thời, tự biến mất. */
  readonly notice = signal('');

  readonly roomName = signal('');
  readonly roomCode = signal('');
  readonly memberId = signal('');
  /** Bí mật của ghế này, dùng khi gọi các API dành cho người trong phòng. */
  readonly memberToken = signal('');
  readonly playback = signal<Playback | null>(null);
  readonly members = signal<Member[]>([]);
  readonly queue = signal<QueueItem[]>([]);
  readonly locked = signal(false);
  /** Phòng không có cuộc gọi, mọi người chỉ xem cùng nhau. */
  readonly watchOnly = signal(false);
  readonly chat = signal<ChatEntry[]>([]);
  private readonly videoFailures = signal<{ seq: number; memberIds: string[] } | null>(null);
  /** Id những người mà YouTube không cho phát video hiện tại. */
  readonly cannotWatch = computed(() => {
    const failures = this.videoFailures();
    return failures && failures.seq === this.playback()?.seq ? failures.memberIds : [];
  });
  readonly reactions = signal<Reaction[]>([]);

  readonly me = computed(() => this.members().find((member) => member.id === this.memberId()));
  readonly isHost = computed(() => this.me()?.host ?? false);
  readonly canControl = computed(
    () => this.status() === 'joined' && (!this.locked() || this.isHost()),
  );

  private socket?: WebSocket;
  private code = '';
  private nickname = '';
  private retries = 0;
  private nextReactionId = 0;
  private pingTimer?: ReturnType<typeof setTimeout>;
  private retryTimer?: ReturnType<typeof setTimeout>;
  private noticeTimer?: ReturnType<typeof setTimeout>;
  private onCallToken?: (access: CallAccess) => void;

  join(code: string, nickname: string): void {
    this.code = code;
    this.nickname = nickname;
    this.retries = 0;
    this.closedReason.set('');
    this.status.set('connecting');
    this.connect();
  }

  send(message: ClientMessage): void {
    if (this.socket?.readyState === WebSocket.OPEN) {
      this.socket.send(JSON.stringify(message));
    }
  }

  /** Rời phòng và trả ghế ngay. */
  leave(): void {
    this.send({ type: 'leave' });
    this.storage.clearSeat(this.code);
    this.disconnect();
  }

  /** Token ngắn hạn để vào cuộc gọi, chỉ cấp cho người đang giữ ghế. */
  requestCallToken(): Promise<CallAccess> {
    return new Promise((resolve, reject) => {
      const timer = setTimeout(
        () => reject(new Error('No call token received')),
        CALL_TOKEN_TIMEOUT_MS,
      );
      this.onCallToken = (access) => {
        clearTimeout(timer);
        resolve(access);
      };
      this.send({ type: 'callToken' });
    });
  }

  ngOnDestroy(): void {
    this.disconnect();
    clearTimeout(this.noticeTimer);
  }

  private connect(): void {
    // Tính từ <base href>, vì app có thể chạy dưới một đường dẫn con
    const url = new URL('ws', document.baseURI);
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
    const socket = new WebSocket(url);
    this.socket = socket;

    socket.onopen = () => void this.sendJoin(socket);
    socket.onmessage = (event) => this.receive(JSON.parse(event.data) as ServerMessage);
    socket.onclose = () => {
      clearTimeout(this.pingTimer);
      if (this.status() !== 'closed') {
        this.scheduleReconnect();
      }
    };
  }

  private async sendJoin(socket: WebSocket): Promise<void> {
    if (this.retries > 0 && this.auth.session()) {
      // Server có thể vừa khởi động lại và không còn nhận access token cũ
      await this.auth.refresh();
    }
    const accessToken = await this.auth.accessToken();
    if (socket !== this.socket) {
      return;
    }
    this.send({
      type: 'join',
      code: this.code,
      nickname: this.nickname,
      memberToken: this.storage.seat(this.code)?.memberToken,
      hostToken: this.storage.hostToken(this.code),
      browserId: this.storage.browserId(),
      accessToken,
    });
  }

  private scheduleReconnect(): void {
    this.status.set('reconnecting');
    const delay = Math.min(1_000 * 2 ** this.retries++, MAX_RETRY_DELAY_MS);
    // Cộng ngẫu nhiên để cả phòng không cùng nối lại một lúc khi server khởi động lại.
    this.retryTimer = setTimeout(() => this.connect(), delay + Math.random() * 500);
  }

  private disconnect(): void {
    this.status.set('closed');
    clearTimeout(this.pingTimer);
    clearTimeout(this.retryTimer);
    this.socket?.close();
  }

  private receive(message: ServerMessage): void {
    switch (message.type) {
      case 'welcome':
        this.onWelcome(message);
        break;
      case 'pong':
        this.clock.addPong(message.clientTime, message.serverTime);
        break;
      case 'playback':
        this.playback.set(message.playback);
        break;
      case 'members':
        this.members.set(message.members);
        break;
      case 'queue':
        this.queue.set(message.queue);
        break;
      case 'lock':
        this.locked.set(message.locked);
        break;
      case 'videoFailures':
        this.videoFailures.set(message);
        break;
      case 'watchOnly':
        this.watchOnly.set(message.watchOnly);
        break;
      case 'chat':
        this.chat.update((entries) => [...entries, message.entry].slice(-MAX_CHAT_ENTRIES));
        break;
      case 'reaction':
        this.showReaction(message.memberId, message.emoji);
        break;
      case 'callToken':
        this.onCallToken?.(message);
        break;
      case 'error':
        if (message.fatal) {
          this.closedReason.set(message.message);
          this.disconnect();
          if (message.code === 'SESSION_ENDED') {
            // Không còn session thì App chuyển sang trang đăng nhập
            void this.auth.refresh();
          }
        } else {
          this.showNotice(message.message);
        }
        break;
    }
  }

  private onWelcome(message: WelcomeMessage): void {
    this.retries = 0;
    this.clock.reset(message.serverTime);
    this.storage.saveSeat(this.code, {
      nickname: this.nickname,
      memberToken: message.memberToken,
    });
    this.roomCode.set(this.code);
    this.memberId.set(message.memberId);
    this.memberToken.set(message.memberToken);
    this.roomName.set(message.roomName);
    this.members.set(message.members);
    this.queue.set(message.queue);
    this.locked.set(message.locked);
    this.watchOnly.set(message.watchOnly);
    // Server gửi lại ngay sau message này nếu vẫn còn ai không xem được
    this.videoFailures.set(null);
    this.chat.set(message.chat);
    this.playback.set(message.playback);
    this.status.set('joined');
    this.ping(FIRST_PINGS);
  }

  /** Ping nhanh vài lần đầu để có clock offset tốt sớm, sau đó ping thưa. */
  private ping(fastPingsLeft: number): void {
    this.send({ type: 'ping', clientTime: this.clock.local() });
    this.pingTimer = setTimeout(
      () => this.ping(Math.max(0, fastPingsLeft - 1)),
      fastPingsLeft > 1 ? FIRST_PING_INTERVAL_MS : PING_INTERVAL_MS,
    );
  }

  private showReaction(memberId: string, emoji: string): void {
    const reaction = { id: this.nextReactionId++, memberId, emoji };
    this.reactions.update((reactions) => [...reactions, reaction]);
    setTimeout(
      () => this.reactions.update((reactions) => reactions.filter((r) => r !== reaction)),
      REACTION_LIFETIME_MS,
    );
  }

  private showNotice(text: string): void {
    this.notice.set(text);
    clearTimeout(this.noticeTimer);
    this.noticeTimer = setTimeout(() => this.notice.set(''), NOTICE_LIFETIME_MS);
  }
}
