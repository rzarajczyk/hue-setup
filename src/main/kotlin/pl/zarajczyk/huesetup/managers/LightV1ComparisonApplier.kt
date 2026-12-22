package pl.zarajczyk.huesetup.managers

import pl.zarajczyk.huesetup.configuration.LightDefinition
import pl.zarajczyk.huesetup.hue.apiclient.*
import pl.zarajczyk.huesetup.hue.systemclient.HueSystemClient

class LightV1ComparisonApplier(private val hue: HueSystemClient) :
    ComparisonApplier<LightDefinition, LightV1, LightStatus> {

    private val desiredMembers = mutableMapOf<Group, MutableSet<Reference>>()

    override fun begin() {
        desiredMembers.clear()
        hue.refresh()
    }

    override fun end() {
        val rooms = desiredMembers.filterKeys { it.type == RType.room }
        val zones = desiredMembers.filterKeys { it.type == RType.zone }

        // Free devices from their old rooms before assigning them to new rooms.
        val roomsAfterRemovals = rooms.mapValues { (room, members) ->
            val retained = room.children.filter { it in members }
            if (retained != room.children) updateMembers(hue.apiClient.rooms, room, retained)
            retained
        }
        for ((room, members) in rooms) {
            if (members != roomsAfterRemovals.getValue(room).toSet()) {
                updateMembers(hue.apiClient.rooms, room, members.toList())
            }
        }
        for ((zone, members) in zones) {
            if (members != zone.children.toSet()) {
                updateMembers(hue.apiClient.zones, zone, members.toList())
            }
        }
    }

    private fun updateMembers(module: GroupsModule, group: Group, children: List<Reference>) {
        module.replaceChildren(group, children)
        println("✔ Updated membership of ${group.type} ≪${group.metadata.name}≫")
    }

    override fun getExistingResources() = hue.apiClient.v1_lights.list().values.map { HueEntityWrapper(it.mac(), it) }

    override fun onUnwanted(hueEntityWrapper: HueEntityWrapper<LightV1>) {
        println("Light ≪${hueEntityWrapper.uid}≫ (${hueEntityWrapper.entity.name}) exists, but is NOT MENTIONED in the config")
    }

    override fun onMissing(definition: LightDefinition) {
        println("Light ≪${definition.uid()}≫ is MISSING")
    }

    override fun onIncorrect(
        definition: LightDefinition,
        status: LightStatus,
        hueEntityWrapper: HueEntityWrapper<LightV1>
    ) {
        status.expectedName?.let { expectedName ->
            print("Light ≪${definition.uid()}≫ (${definition.name}) is incorrect - expected name ≪$expectedName≫, actual ≪${hueEntityWrapper.entity.name}≫")
            System.out.flush()
            hue.apiClient.v1_lights.rename(hueEntityWrapper.entity.id, expectedName)
            println(" - ✔ CORRECTED")
        }
        for ((group, child, shouldBeMember) in status.membershipChanges) {
            val members = desiredMembers.getOrPut(group) { group.children.toMutableSet() }
            if (shouldBeMember) {
                members.add(child)
            } else {
                members.remove(child)
            }
        }
    }

    override fun onCorrect(definition: LightDefinition, hueEntityWrapper: HueEntityWrapper<LightV1>) {
        println("✔ Light ≪${definition.uid()}≫ (${definition.name}) is fine")
    }

    override fun checkCorrectness(
        definition: LightDefinition,
        hueEntityWrapper: HueEntityWrapper<LightV1>
    ): LightStatus? {
        val light = hueEntityWrapper.entity
        val expectedName = getExpectedName(definition.name, light).takeIf { it != light.name }
        val lightRef = hue.findLightByV1Id(light.id).asReference()
        val deviceRef = hue.findDeviceByServiceReference(lightRef).asReference()
        val membershipChanges =
            compareMembership(hue.rooms(), definition.rooms.map(hue::findRoom).toSet(), deviceRef) +
            compareMembership(hue.zones(), definition.zones.map(hue::findZone).toSet(), lightRef)
        return LightStatus(expectedName, membershipChanges)
            .takeIf { expectedName != null || membershipChanges.isNotEmpty() }
    }

    private fun compareMembership(
        groups: Collection<Group>,
        expectedGroups: Set<Group>,
        child: Reference
    ): List<GroupMembershipChange> = groups.mapNotNull { group ->
        val shouldBeMember = group in expectedGroups
        if (shouldBeMember == (child in group.children)) null
        else GroupMembershipChange(group, child, shouldBeMember)
    }

    private fun getExpectedName(name: String, light: LightV1): String {
        val type = light.parseLightType()
        val maxlumen = light.capabilities.control.maxlumen
        return when (type) {
            LightV1Type.SMART_PLUG -> name
            LightV1Type.COLOR -> "$name /color $maxlumen"
            LightV1Type.WHITE_AMBIANCE -> "$name /amb $maxlumen"
            LightV1Type.WHITE -> "$name /white $maxlumen"
            LightV1Type.OTHER -> name
        }
    }
}

data class LightStatus(
    val expectedName: String?,
    val membershipChanges: List<GroupMembershipChange>
) : Status

data class GroupMembershipChange(val group: Group, val child: Reference, val shouldBeMember: Boolean)
