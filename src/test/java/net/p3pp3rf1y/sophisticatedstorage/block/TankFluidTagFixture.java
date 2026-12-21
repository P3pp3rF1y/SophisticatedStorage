package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class TankFluidTagFixture implements AutoCloseable {
	enum Mode {
		ORDINARY, GASEOUS_ONLY, LIGHTER_THAN_AIR
	}

	private final Registry.PendingTags<Fluid> originalTags;

	private TankFluidTagFixture(Fluid fluid, Mode mode) {
		originalTags = BuiltInRegistries.FLUID.prepareTagReload(new TagLoader.LoadResult<>(Registries.FLUID, currentTags()));
		Map<TagKey<Fluid>, List<Holder<Fluid>>> tags = currentTags();
		Holder.Reference<Fluid> holder = fluid.builtInRegistryHolder();
		for (TagKey<Fluid> tag : List.of(Tags.Fluids.GASEOUS, Tags.Fluids.LIGHTER_THAN_AIR)) {
			tags.computeIfAbsent(tag, ignored -> new ArrayList<>()).remove(holder);
		}
		switch (mode) {
			case ORDINARY -> {
			}
			case GASEOUS_ONLY -> tags.get(Tags.Fluids.GASEOUS).add(holder);
			case LIGHTER_THAN_AIR -> tags.get(Tags.Fluids.LIGHTER_THAN_AIR).add(holder);
		}
		BuiltInRegistries.FLUID.prepareTagReload(new TagLoader.LoadResult<>(Registries.FLUID, tags)).apply();
	}

	static TankFluidTagFixture withTags(Fluid fluid, Mode mode) {
		return new TankFluidTagFixture(fluid, mode);
	}

	static void initializeVanillaTagsIfAbsent() {
		BuiltInRegistries.FLUID.prepareTagReload(new TagLoader.LoadResult<>(Registries.FLUID, currentTags())).apply();
	}

	private static Map<TagKey<Fluid>, List<Holder<Fluid>>> currentTags() {
		Map<TagKey<Fluid>, List<Holder<Fluid>>> tags = new HashMap<>();
		BuiltInRegistries.FLUID.getTags().forEach(tag -> tags.put(tag.key(), new ArrayList<>(tag.stream().toList())));
		return tags;
	}

	@Override
	public void close() {
		originalTags.apply();
	}
}
