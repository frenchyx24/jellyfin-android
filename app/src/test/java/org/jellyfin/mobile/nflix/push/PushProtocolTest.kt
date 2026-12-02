package org.jellyfin.mobile.nflix.push

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PushProtocolTest : FunSpec({
    test("topics must be private nflix topics") {
        PushProtocol.validTopic("nflix_" + "a1".repeat(24)) shouldBe true
        PushProtocol.validTopic("mfa_" + "a1".repeat(24)) shouldBe false
        PushProtocol.validTopic("nflix_short") shouldBe false
        PushProtocol.validTopic("nflix_../" + "a".repeat(20)) shouldBe false
        PushProtocol.validTopic(null) shouldBe false
    }

    test("origins are https without path, query or credentials") {
        PushProtocol.validOrigin("https://push.miracloud.fr") shouldBe true
        PushProtocol.validOrigin("https://push.miracloud.fr/") shouldBe true
        PushProtocol.validOrigin("http://push.miracloud.fr") shouldBe false
        PushProtocol.validOrigin("https://u:p@push.miracloud.fr") shouldBe false
        PushProtocol.validOrigin("https://push.miracloud.fr/x") shouldBe false
        PushProtocol.validOrigin("http://127.0.0.1") shouldBe true
    }

    test("websocket url resumes from the last event id, else the last 10 minutes") {
        PushProtocol.webSocketUrl("https://push.miracloud.fr", "nflix_t", "AbC123") shouldBe "wss://push.miracloud.fr/nflix_t/ws?since=AbC123"
        PushProtocol.webSocketUrl("https://push.miracloud.fr/", "nflix_t", null) shouldBe "wss://push.miracloud.fr/nflix_t/ws?since=10m"
        PushProtocol.webSocketUrl("https://push.miracloud.fr", "nflix_t", "a&b") shouldBe "wss://push.miracloud.fr/nflix_t/ws?since=10m"
    }

    test("backoff doubles between 2 and 60 seconds") {
        PushProtocol.nextBackoff(2_000) shouldBe 4_000
        PushProtocol.nextBackoff(40_000) shouldBe 60_000
        PushProtocol.nextBackoff(0) shouldBe 2_000
    }

    test("a socket silent past the keepalive is a zombie") {
        PushProtocol.isZombie(1_000, 60_000) shouldBe false
        PushProtocol.isZombie(1_000, 72_000) shouldBe true
        PushProtocol.isZombie(0, 999_999) shouldBe false
    }

    test("ntfy events parse leniently") {
        PushProtocol.parseEvent("""{"id":"x1","event":"message","message":"nflix"}""") shouldBe PushProtocol.Event("x1", "message")
        PushProtocol.parseEvent("garbage") shouldBe null
    }
})
