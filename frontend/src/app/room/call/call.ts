import { Injectable, OnDestroy, computed, effect, inject, signal, untracked } from '@angular/core';
import type {
  Participant,
  RemoteTrack,
  RemoteTrackPublication,
  Room,
  TrackPublishOptions,
  VideoCaptureOptions,
  VideoTrack,
} from 'livekit-client';
import { RoomSocket } from '../room-socket';
import { ViewingSettings } from '../viewing-settings';
import { DeviceKind, MediaSettings, mediaErrorMessage } from './media-settings';

type LiveKit = typeof import('livekit-client');

export type CallState = 'idle' | 'connecting' | 'connected' | 'reconnecting';

/** Cuộc gọi LiveKit của phòng. Thư viện chỉ được tải khi người dùng vào cuộc gọi. */
@Injectable()
export class Call implements OnDestroy {
  private readonly socket = inject(RoomSocket);
  private readonly settings = inject(MediaSettings);
  private readonly viewing = inject(ViewingSettings);

  readonly state = signal<CallState>('idle');
  readonly error = signal('');
  readonly speakerOn = signal(true);
  /** Trình duyệt đang chặn âm thanh, cần một cú click. */
  readonly needsAudioClick = signal(false);

  /** Các map dưới đây dùng id thành viên làm khoá. */
  readonly videos = signal<ReadonlyMap<string, VideoTrack>>(new Map());
  readonly mics = signal<ReadonlyMap<string, boolean>>(new Map());
  readonly speaking = signal<ReadonlySet<string>>(new Set());

  readonly micOn = computed(() => this.mics().get(this.socket.memberId()) ?? false);
  readonly cameraOn = computed(() => this.videos().has(this.socket.memberId()));

  /** Có người khác đang nói, và mình đang nghe được họ. */
  readonly othersSpeaking = computed(
    () =>
      this.speakerOn() &&
      [...this.speaking()].some((memberId) => memberId !== this.socket.memberId()),
  );

  private liveKit?: LiveKit;
  private room?: Room;
  private readonly audioElements = new Set<HTMLMediaElement>();

  constructor() {
    effect(() => {
      const status = this.socket.status();
      const memberId = this.socket.memberId();
      untracked(() => {
        if (status === 'closed') {
          this.leave();
        } else if (this.room && this.room.localParticipant.identity !== memberId) {
          // Backend khởi động lại và cấp ghế mới: vào lại cuộc gọi bằng id mới.
          void this.rejoin();
        }
      });
    });

    effect(() => {
      if (this.socket.watchOnly()) {
        untracked(() => this.leave());
      }
    });

    effect(() => {
      this.viewing.lowPower();
      untracked(() => void this.applyLowPower());
    });
  }

  ngOnDestroy(): void {
    this.leave();
  }

  /** Vào cuộc gọi, rồi bật mic/camera theo lựa chọn trong MediaSettings. */
  async join(): Promise<void> {
    if (this.state() !== 'idle' || this.socket.watchOnly()) {
      return;
    }
    this.state.set('connecting');
    this.error.set('');
    let room: Room | undefined;
    try {
      const [liveKit, access] = await Promise.all([
        import('livekit-client'),
        this.socket.requestCallToken(),
      ]);
      if (this.socket.status() === 'closed' || this.socket.watchOnly()) {
        this.state.set('idle');
        return;
      }
      this.liveKit = liveKit;
      room = this.createRoom(liveKit);
      this.room = room;
      await room.connect(access.url, access.token);
    } catch {
      if (this.room === room) {
        this.leave();
        this.error.set(
          'Không kết nối được cuộc gọi. Có thể mạng này chặn cuộc gọi, hoặc IP của bạn chưa được cho phép. Phim và chat vẫn chạy bình thường.',
        );
      }
      return;
    }
    this.state.set('connected');
    this.receiveVideos();
    this.refresh();
    if (this.settings.startWithMic()) {
      await this.setMic(true);
    }
    if (this.settings.startWithCamera()) {
      await this.setCamera(true);
    }
  }

  leave(): void {
    const room = this.room;
    this.room = undefined;
    void room?.disconnect();
    this.audioElements.forEach((element) => element.remove());
    this.audioElements.clear();
    this.state.set('idle');
    this.needsAudioClick.set(false);
    this.videos.set(new Map());
    this.mics.set(new Map());
    this.speaking.set(new Set());
  }

  async toggleMic(): Promise<void> {
    if (this.state() === 'idle') {
      this.settings.startWithMic.set(true);
      await this.join();
    } else {
      await this.setMic(!this.micOn());
    }
  }

  async toggleCamera(): Promise<void> {
    if (this.state() === 'idle') {
      this.settings.startWithCamera.set(true);
      await this.join();
    } else {
      await this.setCamera(!this.cameraOn());
    }
  }

  toggleSpeaker(): void {
    this.speakerOn.update((on) => !on);
    this.room?.remoteParticipants.forEach((participant) =>
      participant.audioTrackPublications.forEach((publication) =>
        publication.track?.attachedElements.forEach((element) => {
          element.muted = !this.speakerOn();
        }),
      ),
    );
  }

  async startAudio(): Promise<void> {
    await this.room?.startAudio();
  }

  async selectDevice(kind: DeviceKind, deviceId: string): Promise<void> {
    this.settings.select(kind, deviceId);
    try {
      await this.room?.switchActiveDevice(kind, deviceId || 'default');
    } catch {
      this.error.set('Không đổi được sang thiết bị này.');
    }
  }

  /** MediaSettings luôn giữ lựa chọn mic/camera mới nhất, nên join() bật lại đúng như trước. */
  private async rejoin(): Promise<void> {
    this.leave();
    await this.join();
  }

  /** Đổi chế độ khi đang gọi: ngừng nhận webcam của người khác, và gửi lại webcam của mình ở mức mới. */
  private async applyLowPower(): Promise<void> {
    this.receiveVideos();
    this.refresh();
    const camera = this.room?.localParticipant.getTrackPublication(
      this.liveKit!.Track.Source.Camera,
    );
    if (camera?.track && !camera.isMuted) {
      await this.room?.localParticipant.unpublishTrack(camera.track);
      await this.setCamera(true);
    }
  }

  private receiveVideos(): void {
    this.room?.remoteParticipants.forEach((participant) =>
      participant.videoTrackPublications.forEach((publication) => this.receiveVideo(publication)),
    );
  }

  private receiveVideo(publication: RemoteTrackPublication): void {
    publication.setSubscribed(!this.viewing.lowPower());
  }

  private async setMic(on: boolean): Promise<void> {
    this.error.set('');
    this.settings.startWithMic.set(on);
    try {
      await this.room?.localParticipant.setMicrophoneEnabled(on);
    } catch (error) {
      this.error.set(mediaErrorMessage(error, 'mic'));
    }
    this.refresh();
    void this.settings.refreshDevices();
  }

  private async setCamera(on: boolean): Promise<void> {
    this.error.set('');
    this.settings.startWithCamera.set(on);
    try {
      await this.room?.localParticipant.setCameraEnabled(
        on,
        this.cameraCapture(),
        this.cameraPublish(),
      );
    } catch (error) {
      this.error.set(mediaErrorMessage(error, 'camera'));
    }
    this.refresh();
    void this.settings.refreshDevices();
  }

  /** Thông số thấp để máy yếu vẫn vừa xem video vừa gọi được. */
  private cameraCapture(): VideoCaptureOptions {
    return {
      deviceId: this.settings.selected().videoinput || undefined,
      resolution: this.viewing.lowPower()
        ? { width: 320, height: 180, frameRate: 12 }
        : { width: 640, height: 360, frameRate: 20 },
    };
  }

  private cameraPublish(): TrackPublishOptions {
    const { VideoPreset } = this.liveKit!;
    return this.viewing.lowPower()
      ? { simulcast: false, videoEncoding: { maxBitrate: 120_000, maxFramerate: 12 } }
      : {
          simulcast: true,
          videoEncoding: { maxBitrate: 400_000, maxFramerate: 20 },
          videoSimulcastLayers: [new VideoPreset(320, 180, 120_000, 15)],
        };
  }

  private createRoom({ ParticipantEvent, Room, RoomEvent }: LiveKit): Room {
    const selected = this.settings.selected();
    const room = new Room({
      adaptiveStream: true,
      dynacast: true,
      audioCaptureDefaults: {
        deviceId: selected.audioinput || undefined,
        echoCancellation: true,
        noiseSuppression: true,
        autoGainControl: true,
      },
      audioOutput: { deviceId: selected.audiooutput || undefined },
      publishDefaults: {
        // Nhả mic thật sự khi tắt, để đèn báo của trình duyệt cũng tắt theo.
        stopMicTrackOnMute: true,
      },
    });

    // Bỏ qua event của phòng cũ sau khi đã rời hoặc vào lại.
    const current = (handler: () => void) => () => {
      if (this.room === room) {
        handler();
      }
    };
    const refresh = current(() => this.refresh());
    room
      .on(RoomEvent.ParticipantConnected, refresh)
      .on(RoomEvent.ParticipantDisconnected, refresh)
      .on(RoomEvent.TrackPublished, (publication) => {
        if (publication.kind === 'video') {
          this.receiveVideo(publication);
        }
      })
      .on(RoomEvent.TrackMuted, refresh)
      .on(RoomEvent.TrackUnmuted, refresh)
      .on(RoomEvent.LocalTrackPublished, refresh)
      .on(RoomEvent.LocalTrackUnpublished, refresh)
      .on(RoomEvent.TrackSubscribed, (track) => {
        this.playAudio(track);
        refresh();
      })
      .on(RoomEvent.TrackUnsubscribed, (track) => {
        track.detach().forEach((element) => element.remove());
        refresh();
      })
      .on(RoomEvent.ActiveSpeakersChanged, (speakers) =>
        current(() => this.speaking.set(new Set(speakers.map((speaker) => speaker.identity))))(),
      )
      .on(
        RoomEvent.AudioPlaybackStatusChanged,
        current(() => this.needsAudioClick.set(!room.canPlaybackAudio)),
      )
      .on(
        RoomEvent.Reconnecting,
        current(() => this.state.set('reconnecting')),
      )
      .on(
        RoomEvent.Reconnected,
        current(() => this.state.set('connected')),
      )
      .on(
        RoomEvent.Disconnected,
        current(() => {
          // Lỗi lúc đang vào thì join() báo
          if (this.state() !== 'connecting') {
            this.leave();
            this.error.set('Cuộc gọi đã bị ngắt. Bấm mic hoặc camera để vào lại.');
          }
        }),
      );
    room.localParticipant.on(ParticipantEvent.LocalTrackCpuConstrained, () =>
      this.viewing.reportStruggling(),
    );
    return room;
  }

  /** Video được gắn vào ghế bằng VideoTrackDirective; tiếng thì phát bằng thẻ audio ẩn. */
  private playAudio(track: RemoteTrack): void {
    if (track.kind === 'audio') {
      const element = track.attach();
      element.muted = !this.speakerOn();
      element.hidden = true;
      document.body.append(element);
      this.audioElements.add(element);
    }
  }

  private refresh(): void {
    const room = this.room;
    if (!room || !this.liveKit) {
      return;
    }
    const { Camera, Microphone } = this.liveKit.Track.Source;
    const videos = new Map<string, VideoTrack>();
    const mics = new Map<string, boolean>();
    const people: Participant[] = [room.localParticipant, ...room.remoteParticipants.values()];
    for (const person of people) {
      const camera = person.getTrackPublication(Camera);
      // Webcam người khác biến mất ngay khi bật tiết kiệm, không chờ server xác nhận
      const hidden = person !== room.localParticipant && this.viewing.lowPower();
      if (camera?.videoTrack && !camera.isMuted && !hidden) {
        videos.set(person.identity, camera.videoTrack);
      }
      const mic = person.getTrackPublication(Microphone);
      mics.set(person.identity, !!mic && !mic.isMuted);
    }
    this.videos.set(videos);
    this.mics.set(mics);
  }
}
