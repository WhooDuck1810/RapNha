package com.rapnha.account;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "account")
public class Account {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "google_subject")
	private String googleSubject;

	@Column(name = "display_name")
	private String displayName;

	@Column(name = "avatar_url")
	private String avatarUrl;

	@Column(name = "created_at")
	private Instant createdAt;

	protected Account() {
		// JPA cần constructor rỗng
	}

	Account(String googleSubject, Instant createdAt) {
		this.googleSubject = googleSubject;
		this.createdAt = createdAt;
	}

	void updateProfile(String displayName, String avatarUrl) {
		this.displayName = displayName;
		this.avatarUrl = avatarUrl;
	}

	public UUID getId() {
		return id;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getAvatarUrl() {
		return avatarUrl;
	}

}
