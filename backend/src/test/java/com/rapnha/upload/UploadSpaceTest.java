package com.rapnha.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Clock;
import java.util.UUID;

import com.rapnha.room.RoomMember;
import com.rapnha.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.util.unit.DataSize;

class UploadSpaceTest {

	private static final long GB = DataSize.ofGigabytes(1).toBytes();

	private final UploadedVideoRepository videos = mock(UploadedVideoRepository.class);

	private final WorkFiles workFiles = mock(WorkFiles.class);

	private final UploadService uploads = new UploadService(videos, workFiles, mock(VideoStorage.class),
			mock(ConversionQueue.class),
			new UploadProperties(true, "data", DataSize.ofGigabytes(20), DataSize.ofGigabytes(100),
					DataSize.ofGigabytes(4), "ffmpeg", 1, "1g"),
			Clock.systemUTC());

	@BeforeEach
	void saveReturnsTheVideo() {
		when(videos.save(any())).thenAnswer((call) -> call.getArgument(0));
	}

	@Test
	void acceptsAFileOfExactlyTwentyGigabytes() throws IOException {
		when(workFiles.freeBytes()).thenReturn(650 * GB);
		assertThat(create(20 * GB).getSizeBytes()).isEqualTo(20 * GB);
		assertThatThrownBy(() -> create(20 * GB + 1)).isInstanceOf(ApiException.class).hasMessageContaining("quá lớn");
	}

	@Test
	void refusesAFileThatWouldFillTheDrive() throws IOException {
		when(workFiles.freeBytes()).thenReturn(20 * GB);
		create(15 * GB);
		assertThatThrownBy(() -> create(17 * GB)).isInstanceOf(ApiException.class).hasMessageContaining("hết chỗ");
	}

	@Test
	void countsFilesThatAreStillBeingSent() throws IOException {
		when(workFiles.freeBytes()).thenReturn(20 * GB);
		when(videos.totalSizeBytes(UploadStatus.UPLOADING)).thenReturn(10 * GB);
		create(5 * GB);
		assertThatThrownBy(() -> create(7 * GB)).isInstanceOf(ApiException.class).hasMessageContaining("hết chỗ");
	}

	private UploadedVideo create(long size) {
		return uploads.create(new RoomMember(UUID.randomUUID(), "ABC234", "m1", "Chủ", true, null),
				new CreateUploadRequest("Phim", size, true));
	}

}
