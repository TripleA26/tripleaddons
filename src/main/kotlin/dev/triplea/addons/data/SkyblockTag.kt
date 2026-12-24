package dev.triplea.addons.data

import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData

/** What Hypixel writes on the item: its id, upgrades... */
fun ItemStack.skyblockTag(): CompoundTag = getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()

/** "GYROKINETIC_WAND", or "" for the items that aren't from SkyBlock. */
fun ItemStack.skyblockId(): String = skyblockTag().getStringOr("id", "")
