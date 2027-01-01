package tachiyomi.domain.release.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

class GetApplicationReleaseTest {

    private lateinit var getApplicationRelease: GetApplicationRelease
    private lateinit var releaseService: ReleaseService

    @BeforeEach
    fun beforeEach() {
        releaseService = mockk()

        getApplicationRelease = GetApplicationRelease(releaseService)
    }

    @Test
    fun `When has update but is nightly expect new update`() = runTest {
        val release = Release(
            "r2000",
            "info",
            "http://example.com/release_link",
            "http://example.com/release_link.apk",
        )

        coEvery { releaseService.latest(any()) } returns release

        val result = getApplicationRelease.await(
            GetApplicationRelease.Arguments(
                isFoss = false,
                isNightly = true,
                commitCount = 1000,
                versionName = "",
                repository = "test",
            ),
        )

        (result as GetApplicationRelease.Result.NewUpdate).release shouldBe GetApplicationRelease.Result.NewUpdate(
            release,
        ).release
    }

    @Test
    fun `When has update expect new update`() = runTest {
        val release = Release(
            "v2.0.0",
            "info",
            "http://example.com/release_link",
            "http://example.com/release_link.apk",
        )

        coEvery { releaseService.latest(any()) } returns release

        val result = getApplicationRelease.await(
            GetApplicationRelease.Arguments(
                isFoss = false,
                isNightly = false,
                commitCount = 0,
                versionName = "v1.0.0",
                repository = "test",
            ),
        )

        (result as GetApplicationRelease.Result.NewUpdate).release shouldBe GetApplicationRelease.Result.NewUpdate(
            release,
        ).release
    }

    @Test
    fun `When has no update expect no new update`() = runTest {
        val release = Release(
            "v1.0.0",
            "info",
            "http://example.com/release_link",
            "http://example.com/release_link.apk",
        )

        coEvery { releaseService.latest(any()) } returns release

        val result = getApplicationRelease.await(
            GetApplicationRelease.Arguments(
                isFoss = false,
                isNightly = false,
                commitCount = 0,
                versionName = "v2.0.0",
                repository = "test",
            ),
        )

        result shouldBe GetApplicationRelease.Result.NoNewUpdate
    }

    @Test
    fun `When has higher krold fork revision on same base version expect new update`() = runTest {
        val release = Release(
            "v0.21.3-krold.2",
            "info",
            "http://example.com/release_link",
            "http://example.com/release_link.apk",
        )

        coEvery { releaseService.latest(any()) } returns release

        val fromRev1 = getApplicationRelease.await(
            GetApplicationRelease.Arguments(
                isFoss = true,
                isNightly = false,
                commitCount = 0,
                versionName = "0.21.3-krold.1",
                repository = "K3vR0ld4n/mihon-krold",
            ),
        )
        (fromRev1 as GetApplicationRelease.Result.NewUpdate).release shouldBe release

        val fromUnnumbered = getApplicationRelease.await(
            GetApplicationRelease.Arguments(
                isFoss = true,
                isNightly = false,
                commitCount = 0,
                versionName = "0.21.3",
                repository = "K3vR0ld4n/mihon-krold",
            ),
        )
        (fromUnnumbered as GetApplicationRelease.Result.NewUpdate).release shouldBe release
    }

    @Test
    fun `When on same or newer krold revision expect no new update`() = runTest {
        val release = Release(
            "v0.21.3-krold.2",
            "info",
            "http://example.com/release_link",
            "http://example.com/release_link.apk",
        )

        coEvery { releaseService.latest(any()) } returns release

        val same = getApplicationRelease.await(
            GetApplicationRelease.Arguments(
                isFoss = true,
                isNightly = false,
                commitCount = 0,
                versionName = "0.21.3-krold.2",
                repository = "K3vR0ld4n/mihon-krold",
            ),
        )
        same shouldBe GetApplicationRelease.Result.NoNewUpdate

        val newer = getApplicationRelease.await(
            GetApplicationRelease.Arguments(
                isFoss = true,
                isNightly = false,
                commitCount = 0,
                versionName = "0.21.3-krold.10",
                repository = "K3vR0ld4n/mihon-krold",
            ),
        )
        newer shouldBe GetApplicationRelease.Result.NoNewUpdate
    }

    @Test
    fun `When upstream base version increases with reset krold revision expect new update`() = runTest {
        val release = Release(
            "v0.21.4-krold.1",
            "info",
            "http://example.com/release_link",
            "http://example.com/release_link.apk",
        )

        coEvery { releaseService.latest(any()) } returns release

        val result = getApplicationRelease.await(
            GetApplicationRelease.Arguments(
                isFoss = true,
                isNightly = false,
                commitCount = 0,
                versionName = "0.21.3-krold.9",
                repository = "K3vR0ld4n/mihon-krold",
            ),
        )
        (result as GetApplicationRelease.Result.NewUpdate).release shouldBe release
    }
}
