package com.rapnha.call;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import io.livekit.server.AccessToken;
import io.livekit.server.CanPublishData;
import io.livekit.server.CanPublishSources;
import io.livekit.server.CanSubscribe;
import io.livekit.server.RoomJoin;
import io.livekit.server.RoomName;
import io.livekit.server.RoomServiceClient;
import livekit.LivekitModels.ParticipantInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

/**
 * Cấp token vào cuộc gọi LiveKit và đưa người không còn ghế ra khỏi cuộc gọi. Tên phòng LiveKit là mã vé,
 * identity là id của thành viên.
 */
@Service
@EnableConfigurationProperties(CallProperties.class)
public class CallService {

	/** Chỉ cần đủ lâu để kết nối; sau đó LiveKit tự gia hạn cho người đang ở trong cuộc gọi. */
	private static final long TOKEN_TTL_MILLIS = 60_000;

	private static final Logger log = LoggerFactory.getLogger(CallService.class);

	private final CallProperties properties;

	private final RoomServiceClient liveKit;

	public CallService(CallProperties properties) {
		this.properties = properties;
		this.liveKit = RoomServiceClient.createClient(properties.apiUrl(), properties.apiKey(),
				properties.apiSecret());
	}

	public String url() {
		return properties.url();
	}

	public String createToken(String roomCode, String memberId, String nickname) {
		AccessToken token = new AccessToken(properties.apiKey(), properties.apiSecret());
		token.setIdentity(memberId);
		token.setName(nickname);
		token.setTtl(TOKEN_TTL_MILLIS);
		token.addGrants(new RoomJoin(true), new RoomName(roomCode), new CanSubscribe(true),
				new CanPublishSources(List.of("camera", "microphone")), new CanPublishData(false));
		return token.toJwt();
	}

	/** Không chờ kết quả, nên gọi được khi đang giữ lock của phòng. */
	public void remove(String roomCode, String memberId) {
		liveKit.removeParticipant(roomCode, memberId).enqueue(new LoggingCallback<>("remove participant"));
	}

	/**
	 * Token cũ vẫn dùng được cho đến khi hết hạn, nên người vừa bị mời ra có thể nối lại. Hàm này được gọi định
	 * kỳ để đưa ra bất kỳ ai trong cuộc gọi mà không còn giữ ghế.
	 */
	public void removeStrangers(String roomCode, Supplier<Set<String>> seatedMembers) {
		liveKit.listParticipants(roomCode).enqueue(new LoggingCallback<List<ParticipantInfo>>("list participants") {
			@Override
			public void onResponse(Call<List<ParticipantInfo>> call, Response<List<ParticipantInfo>> response) {
				if (response.body() == null) {
					return;
				}
				Set<String> seated = seatedMembers.get();
				response.body()
					.stream()
					.map(ParticipantInfo::getIdentity)
					.filter((identity) -> !seated.contains(identity))
					.forEach((identity) -> remove(roomCode, identity));
			}
		});
	}

	private static class LoggingCallback<T> implements Callback<T> {

		private final String action;

		LoggingCallback(String action) {
			this.action = action;
		}

		@Override
		public void onResponse(Call<T> call, Response<T> response) {
			// 404 là bình thường: người đó chưa từng vào cuộc gọi
			if (!response.isSuccessful() && response.code() != 404) {
				log.warn("LiveKit could not {}: HTTP {}", action, response.code());
			}
		}

		@Override
		public void onFailure(Call<T> call, Throwable error) {
			log.warn("LiveKit could not {}: {}", action, error.toString());
		}

	}

}
