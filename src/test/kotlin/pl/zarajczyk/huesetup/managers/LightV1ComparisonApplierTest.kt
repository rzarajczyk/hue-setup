package pl.zarajczyk.huesetup.managers

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import pl.zarajczyk.huesetup.configuration.ConfiguredGroupReference
import pl.zarajczyk.huesetup.configuration.GroupArchetype
import pl.zarajczyk.huesetup.configuration.LightDefinition
import pl.zarajczyk.huesetup.configuration.MacAddress
import pl.zarajczyk.huesetup.hue.apiclient.*
import pl.zarajczyk.huesetup.hue.httpclient.HueHttpClient
import pl.zarajczyk.huesetup.hue.httpclient.HueJson
import pl.zarajczyk.huesetup.hue.systemclient.HueSystemClient
import java.time.Instant

class LightV1ComparisonApplierTest {
    @Test
    fun `renames and moves lights together while preserving other group members`() {
        val json = HueJson()
        val lights = (1..4).associate { it.toString() to light(it) }.toMutableMap()
        val devices = lights.keys.map { id ->
            Device(
                RType.device, "device-$id", null,
                DeviceProductData("Plug", "OSRAM", "Plug", Archetype.plug, false, "1", null),
                DeviceMetadata("Plug $id", Archetype.plug),
                listOf(Reference("light-$id", RType.light))
            )
        }
        val lightServices = lights.keys.map { Light(RType.light, "light-$it", "/lights/$it") }
        val groups = listOf(
            group("Hall", RType.room, "device-1", "device-3", "device-4"),
            group("Office", RType.room, "device-2"),
            group("Evening", RType.zone, "light-3", "light-4")
        ).associateBy { it.id }.toMutableMap()
        val updates = mutableListOf<String>()
        val http = HueHttpClient("bridge.test", "test-token") { url, body, method, _ ->
            val resource = url.path.removePrefix("/clip/v2").removePrefix("/api/test-token")
            when {
                method == "GET" -> when (resource) {
                    "/lights" -> json.serialize(lights)
                    "/sensors" -> "{}"
                    "/resource/room" -> json.serialize(Groups(groups.values.filter { it.type == RType.room }))
                    "/resource/zone" -> json.serialize(Groups(groups.values.filter { it.type == RType.zone }))
                    "/resource/device" -> json.serialize(Devices(devices))
                    "/resource/light" -> json.serialize(Lights(lightServices))
                    "/resource/scene", "/resource/zigbee_connectivity" -> """{"data":[]}"""
                    else -> error("Unexpected GET $resource")
                }
                method == "PUT" && resource.startsWith("/lights/") -> {
                    val id = resource.substringAfterLast("/")
                    val update = json.v1Deserialize(requireNotNull(body), LightV1Update::class)
                    lights[id] = lights.getValue(id).copy(name = update.name)
                    updates.add(resource)
                    """[{"success":{"/lights/$id/name":"${update.name}"}}]"""
                }
                method == "PUT" && resource.startsWith("/resource/") -> {
                    val group = groups.getValue(resource.substringAfterLast("/"))
                    val update = json.v2Deserialize(requireNotNull(body), GroupUpdate::class)
                    val children = requireNotNull(update.children)
                    if (group.type == RType.room) {
                        val otherRooms = groups.values.filter { it.type == RType.room && it.id != group.id }
                        check(otherRooms.none { room -> room.children.any { it in children } })
                    }
                    groups[group.id] = group.copy(children = children)
                    updates.add(resource)
                    json.serialize(ModificationResponse(emptyList(), listOf(group.asReference())))
                }
                else -> error("Unexpected $method $resource")
            }
        }
        val manager = ComparingManager(
            listOf(
                definition(1, "Desk", "Office", listOf("Evening")),
                definition(2, "Plug 2", "Hall", listOf("Evening")),
                definition(3, "Plug 3", "Hall", emptyList())
            ),
            LightV1ComparisonApplier(HueSystemClient(HueApiClient(http)))
        )

        manager.run()

        lights.getValue("1").name shouldBe "Desk"
        groups.getValue("hall").children.map { it.rid }.toSet() shouldBe setOf("device-2", "device-3", "device-4")
        groups.getValue("office").children.map { it.rid } shouldBe listOf("device-1")
        groups.getValue("evening").children.map { it.rid }.toSet() shouldBe setOf("light-1", "light-2", "light-4")
        updates.count { it == "/resource/zone/evening" } shouldBe 1

        updates.clear()
        manager.run()
        updates shouldBe emptyList()
    }

    private fun group(name: String, type: RType, vararg children: String): Group {
        val childType = if (type == RType.room) RType.device else RType.light
        return Group(
            id = name.lowercase(),
            type = type,
            children = children.map { Reference(it, childType) },
            metadata = GroupMetadata(name, GroupArchetype.other)
        )
    }

    private fun definition(id: Int, name: String, room: String, zones: List<String>) = LightDefinition(
        name, MacAddress(mac(id)), listOf(ConfiguredGroupReference(room)), zones.map(::ConfiguredGroupReference)
    )

    private fun mac(id: Int) = "00:11:22:33:44:0$id"

    private fun light(id: Int) = LightV1(
        name = "Plug $id",
        type = "On/Off plug-in unit",
        modelid = "Plug",
        manufacturername = "OSRAM",
        productname = "Plug",
        uniqueid = "${mac(id)}-03",
        swversion = "1",
        config = LightV1Config("classicbulb", "functional", "omnidirectional"),
        swupdate = LightV1SwUpdate("notupdatable", Instant.EPOCH),
        capabilities = LightV1Capabilities(
            false,
            LightV1CapabilitiesControl(null, null, null, null, null),
            LightV1CapabilitiesStreaming(false, false)
        ),
        state = LightV1State(true, null, null, "select", null, "homeautomation", true)
    )
}
