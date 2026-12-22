package pl.zarajczyk.huesetup.hue.httpclient

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import pl.zarajczyk.huesetup.hue.apiclient.LightV1Type
import pl.zarajczyk.huesetup.hue.apiclient.LightsV1

class HueJsonV1Test {

    private val json = HueJson()

    @Test
    fun `should parse object type`() {
        // given
        val response = """ { "test": "abc" } """

        // when
        val output = json.v1Deserialize(response, HTestAbc::class)

        // then
        output.test shouldBe "abc"
    }

    @Test
    fun `should parse success`() {
        // given
        val response = """[ { "success": {"id": 5} } ] """

        // when
        val output = json.v1Deserialize(response, HTestSuccess::class)

        // then
        output.value.size shouldBe 1
        output.value.first().success.id shouldBe 5
    }

    @Test
    fun `should parse an OSRAM plug without startup settings`() {
        val response = """
            {
                "1": {
                    "state": {"on": true, "alert": "select", "mode": "homeautomation", "reachable": false},
                    "swupdate": {"state": "notupdatable", "lastinstall": "2026-01-01T10:00:00"},
                    "type": "On/Off plug-in unit",
                    "name": "On/Off plug 1",
                    "modelid": "Plug 01",
                    "manufacturername": "OSRAM",
                    "productname": "On/Off plug",
                    "capabilities": {
                        "certified": false,
                        "control": {},
                        "streaming": {"renderer": false, "proxy": false}
                    },
                    "config": {"archetype": "classicbulb", "function": "functional", "direction": "omnidirectional"},
                    "uniqueid": "00:11:22:33:44:55:66:77-03",
                    "swversion": "V1.04.12"
                }
            }
        """.trimIndent()

        val plug = json.v1Deserialize(response, LightsV1::class).value.getValue("1")

        plug.config.startup shouldBe null
        plug.parseLightType() shouldBe LightV1Type.SMART_PLUG
    }

    @Test
    fun `should parse error type`() {
        // given
        val response = """
            [
                {
                    "error": {
                        "type": 5,
                        "address": "test-address",
                         "description": "test-description"
                    }
                }
            ]
        """.trimIndent()

        // when
        val exception = assertThrows<HueErrorResponse> {
            json.v1Deserialize(response, HTestAbc::class)
        }

        // then
        exception.details.size shouldBe 1
        with(exception.details.first()) {
            type shouldBe 5
            address shouldBe "test-address"
            description shouldBe "test-description"
        }
    }

    private data class HTestAbc(
        val test: String
    )

    private data class HTestSuccess(
        override val value: List<HTestSuccess1>
    ) : RootWrapper<List<HTestSuccess1>>

    private data class HTestSuccess1(
        val success: Id5
    )

    private data class Id5(
        val id: Int
    )

}

