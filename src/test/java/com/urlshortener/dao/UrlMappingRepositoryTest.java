package com.urlshortener.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.containers.PostgreSQLContainer;

import com.urlshortener.entity.UrlMapping;

/**
 * Repository tests against a real PostgreSQL (Testcontainers) rather than an
 * in-memory database, so the custom JPQL update and the unique constraint are
 * verified on the same engine used in production.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UrlMappingRepositoryTest {

	@ServiceConnection
	static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

	static {
		POSTGRES.start();
	}

	@Autowired
	private UrlMappingRepository repository;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void findsMappingByShortCode() {
		repository.saveAndFlush(new UrlMapping("https://example.com/a", "abc123"));

		assertThat(repository.findByShortCode("abc123"))
				.get()
				.extracting(UrlMapping::getOriginalUrl)
				.isEqualTo("https://example.com/a");
		assertThat(repository.findByShortCode("nope00")).isEmpty();
	}

	@Test
	void detectsExistingOriginalUrl() {
		repository.saveAndFlush(new UrlMapping("https://example.com/b", "def456"));

		assertThat(repository.existsByOriginalUrl("https://example.com/b")).isTrue();
		assertThat(repository.existsByOriginalUrl("https://example.com/other")).isFalse();
	}

	@Test
	void incrementHitCountUpdatesRowInDatabase() {
		repository.saveAndFlush(new UrlMapping("https://example.com/c", "ghi789"));

		assertThat(repository.incrementHitCount("ghi789")).isEqualTo(1);
		assertThat(repository.incrementHitCount("ghi789")).isEqualTo(1);
		entityManager.clear(); // bulk JPQL update bypasses the persistence context

		assertThat(repository.findByShortCode("ghi789").orElseThrow().getHitCount()).isEqualTo(2);
	}

	@Test
	void incrementHitCountForUnknownCodeAffectsNoRows() {
		assertThat(repository.incrementHitCount("zzzzzz")).isZero();
	}

	@Test
	void shortCodeMustBeUnique() {
		repository.saveAndFlush(new UrlMapping("https://example.com/d", "dup001"));

		assertThatThrownBy(() -> repository.saveAndFlush(new UrlMapping("https://example.com/e", "dup001")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}
}
