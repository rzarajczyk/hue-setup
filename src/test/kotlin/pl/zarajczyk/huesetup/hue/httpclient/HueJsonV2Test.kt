package pl.zarajczyk.huesetup.hue.httpclient

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import pl.zarajczyk.huesetup.hue.apiclient.Reference
import pl.zarajczyk.huesetup.hue.apiclient.RType

class HueJsonV2Test {

    private val json = HueJson()

    @Test
    fun `should parse object type`() {
        // given
        val response = """ { "test": "abc" } """

        // when
        val output = json.v2Deserialize(response, HTestAbc::class)

        // then
        output.test shouldBe "abc"
    }

    @Test
    fun `should parse a switch input configuration reference`() {
        val response = """{"rid":"switch-input-id","rtype":"switch_input_configuration"}"""

        json.v2Deserialize(response, Reference::class) shouldBe
            Reference("switch-input-id", RType.switch_input_configuration)
    }

    @Test
    fun `should parse success`() {
        // given
        val response = """[ { "success": {"id": 5} } ] """

        // when
        val output = json.v2Deserialize(response, HTestSuccess::class)

        // then
        output.value.size shouldBe 1
        output.value.first().success.id shouldBe 5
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

