package fr.rx0kas.rngoptimizer.worldgen;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a fixed set of chunks and writes one line per chunk:
 * {@code <dimension> <x> <z> blocks=<hash> biomes=<hash> blockEntities=<hash> structures=<hash> entities=<hash>}.
 *
 * <p>Enabled with {@code -Drngoptimizer.worldgenDump=<output file>}. Overworld radius can be changed
 * with {@code -Drngoptimizer.worldgenRadius=<chunks>} (default 16).
 */
public final class WorldgenDumper {
	public static final String DUMP_PROPERTY = "rngoptimizer.worldgenDump";
	/** Generated but not fingerprinted chunks around each area (vanilla edge effects reach 3 chunks). */
	private static final int MARGIN = 4;
	private static final Logger LOGGER = LoggerFactory.getLogger("rngoptimizer-worldgen");

	private WorldgenDumper() {
	}

	private record Area(ResourceKey<Level> dimension, int centerX, int centerZ, int radius) {
	}

	public static boolean isEnabled() {
		return System.getProperty(DUMP_PROPERTY) != null;
	}

	public static void dump(final MinecraftServer server) {
		Path output = Path.of(System.getProperty(DUMP_PROPERTY));
		int overworldRadius = Integer.getInteger("rngoptimizer.worldgenRadius", 16);
		List<Area> areas = List.of(
			new Area(Level.OVERWORLD, 0, 0, overworldRadius),
			new Area(Level.NETHER, 0, 0, 6),
			new Area(Level.END, 0, 0, 5),          // main island, obsidian spikes
			new Area(Level.END, 80, 0, 3)          // outer islands (~1280 blocks out)
		);

		long start = System.nanoTime();
		try {
			Files.createDirectories(output.toAbsolutePath().getParent());
			try (Writer writer = Files.newBufferedWriter(output)) {
				writer.write("# patched=" + isRandomPatched() + " seed=" + server.overworld().getSeed() + "\n");
				int[] totals = new int[5];
				for (Area area : areas) {
					dumpArea(server, area, writer, totals);
				}

				LOGGER.info(
					"World generation dump written to {} in {} s: {} chunks, {} non-air blocks, {} block entities, {} structure starts, {} entities",
					output, (System.nanoTime() - start) / 1_000_000_000L, totals[0], totals[1], totals[2], totals[3], totals[4]
				);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void dumpArea(final MinecraftServer server, final Area area, final Writer writer, final int[] totals) throws IOException {
		ServerLevel level = server.getLevel(area.dimension());
		if (level == null) {
			throw new IllegalStateException("Missing dimension " + area.dimension());
		}

		// Generate everything first (area + margin), then fingerprint only the area.
		// Features can spill a few chunks into their neighbours, and where they overlap the result
		// depends on the order the worker threads generated those neighbours. That order varies
		// between runs even in vanilla, so chunks near the edge of the generated region are not
		// reproducible. With MARGIN generated chunks all around, the fingerprinted ones are.
		int generated = area.radius() + MARGIN;
		for (int x = area.centerX() - generated; x <= area.centerX() + generated; x++) {
			for (int z = area.centerZ() - generated; z <= area.centerZ() + generated; z++) {
				level.getChunk(x, z);
			}
		}

		List<LevelChunk> chunks = new ArrayList<>();
		for (int x = area.centerX() - area.radius(); x <= area.centerX() + area.radius(); x++) {
			for (int z = area.centerZ() - area.radius(); z <= area.centerZ() + area.radius(); z++) {
				chunks.add(level.getChunk(x, z));
			}
		}

		Map<Long, List<String>> entitiesByChunk = new HashMap<>();
		for (Entity entity : level.getAllEntities()) {
			entitiesByChunk.computeIfAbsent(entity.chunkPosition().pack(), k -> new ArrayList<>())
				.add(EntityType.getKey(entity.getType()) + "@" + entity.blockPosition().toShortString());
		}

		String dimension = area.dimension().identifier().toString();
		writeDetails(dimension, chunks);
		for (LevelChunk chunk : chunks) {
			ChunkPos pos = chunk.getPos();
			List<String> entities = entitiesByChunk.getOrDefault(pos.pack(), List.of());
			totals[0]++;
			totals[2] += chunk.getBlockEntities().size();
			totals[3] += chunk.getAllStarts().size();
			totals[4] += entities.size();
			writer.write(dimension + " " + pos.x() + " " + pos.z()
				+ " blocks=" + hex(hashBlocks(chunk, totals))
				+ " biomes=" + hex(hashBiomes(chunk))
				+ " blockEntities=" + hex(hashBlockEntities(level, chunk))
				+ " structures=" + hex(hashStructures(level, chunk))
				+ " entities=" + hex(hashSorted(entities))
				+ "\n");
		}
	}

	/**
	 * Diagnostics: {@code -Drngoptimizer.worldgenDetail=minecraft:the_nether:-6:-4,...} writes every
	 * non-air block of those chunks to {@code <dump>.detail.txt}, to diff two runs block by block.
	 */
	private static void writeDetails(final String dimension, final List<LevelChunk> chunks) throws IOException {
		String wanted = System.getProperty("rngoptimizer.worldgenDetail");
		if (wanted == null) {
			return;
		}

		Path detail = Path.of(System.getProperty(DUMP_PROPERTY) + ".detail.txt");
		try (Writer writer = Files.newBufferedWriter(detail, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND)) {
			for (LevelChunk chunk : chunks) {
				if (!("," + wanted + ",").contains("," + dimension + ":" + chunk.getPos().x() + ":" + chunk.getPos().z() + ",")) {
					continue;
				}

				LevelChunkSection[] sections = chunk.getSections();
				for (int i = 0; i < sections.length; i++) {
					int baseY = chunk.getSectionYFromSectionIndex(i) * 16;
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								var state = sections[i].getBlockState(x, y, z);
								if (!state.isAir()) {
									writer.write(dimension + " " + (chunk.getPos().getMinBlockX() + x) + " " + (baseY + y) + " "
										+ (chunk.getPos().getMinBlockZ() + z) + " " + state + "\n");
								}
							}
						}
					}
				}
			}
		}
	}

	private static long hashBlocks(final LevelChunk chunk, final int[] totals) {
		long h = 1;
		for (LevelChunkSection section : chunk.getSections()) {
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						var state = section.getBlockState(x, y, z);
						if (!state.isAir()) {
							totals[1]++;
						}

						h = mix(h, Block.getId(state));
					}
				}
			}
		}

		return h;
	}

	private static long hashBiomes(final LevelChunk chunk) {
		long h = 2;
		for (LevelChunkSection section : chunk.getSections()) {
			PalettedContainerRO<Holder<Biome>> biomes = section.getBiomes();
			for (int y = 0; y < 4; y++) {
				for (int z = 0; z < 4; z++) {
					for (int x = 0; x < 4; x++) {
						h = mix(h, biomes.get(x, y, z).unwrapKey().map(k -> k.identifier().toString()).orElse("?").hashCode());
					}
				}
			}
		}

		return h;
	}

	private static long hashBlockEntities(final ServerLevel level, final LevelChunk chunk) {
		Map<String, String> sorted = new TreeMap<>();
		for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
			sorted.put(blockEntity.getBlockPos().toShortString(), blockEntity.saveWithoutMetadata(level.registryAccess()).toString());
		}

		return hashSorted(sorted.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList());
	}

	private static long hashStructures(final ServerLevel level, final LevelChunk chunk) {
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		List<String> starts = new ArrayList<>();
		for (Map.Entry<Structure, StructureStart> entry : chunk.getAllStarts().entrySet()) {
			BoundingBox box = entry.getValue().getBoundingBox();
			starts.add(registry.getKey(entry.getKey()) + " " + box + " pieces=" + entry.getValue().getPieces().size());
		}

		return hashSorted(starts);
	}

	private static long hashSorted(final List<String> values) {
		List<String> sorted = new ArrayList<>(values);
		sorted.sort(null);
		long h = 3;
		for (String value : sorted) {
			h = mix(h, value.hashCode());
			h = mix(h, value.length());
		}

		return h;
	}

	/** True when RNG Optimizer's mixins were applied (they leave the vanilla AtomicLong field null). */
	private static boolean isRandomPatched() {
		try {
			Field seed = LegacyRandomSource.class.getDeclaredField("seed");
			seed.setAccessible(true);
			return seed.get(new LegacyRandomSource(0L)) == null;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static long mix(final long h, final long value) {
		long z = (h ^ value) * 0xBF58476D1CE4E5B9L;
		z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
		return z ^ z >>> 31;
	}

	private static String hex(final long value) {
		return String.format("%016x", value);
	}
}
