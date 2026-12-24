package com.rapnha.youtube;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Cache nhỏ trong bộ nhớ: mỗi giá trị có hạn dùng, và giá trị lâu không dùng tới bị bỏ khi đầy. */
class TimedCache<K, V> {

	private record Cached<V>(V value, long expiresAt) {
	}

	private final Map<K, Cached<V>> entries;

	private final long ttlMillis;

	TimedCache(int maxSize, Duration ttl) {
		this.ttlMillis = ttl.toMillis();
		this.entries = new LinkedHashMap<>(16, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<K, Cached<V>> eldest) {
				return size() > maxSize;
			}
		};
	}

	synchronized Optional<V> get(K key, long now) {
		Cached<V> entry = entries.get(key);
		if (entry != null && entry.expiresAt() <= now) {
			entries.remove(key);
			return Optional.empty();
		}
		return Optional.ofNullable(entry).map(Cached::value);
	}

	synchronized void put(K key, V value, long now) {
		entries.put(key, new Cached<>(value, now + ttlMillis));
	}

}
