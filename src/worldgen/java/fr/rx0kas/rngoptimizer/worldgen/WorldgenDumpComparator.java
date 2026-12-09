package fr.rx0kas.rngoptimizer.worldgen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compares world generation dumps written by {@link WorldgenDumper}.
 *
 * <p>Usage: {@code WorldgenDumpComparator <vanilla> <vanilla-control> <modded>}
 * <ol>
 *   <li>vanilla vs vanilla-control proves vanilla itself is deterministic for every compared
 *       category (otherwise the check would be meaningless);</li>
 *   <li>vanilla vs modded is the actual check.</li>
 * </ol>
 * Exits with status 1 on any difference.
 */
public final class WorldgenDumpComparator {
	private static final int MAX_REPORTED = 15;

	private WorldgenDumpComparator() {
	}

	private record Dump(Path path, Map<String, String> header, Map<String, Map<String, String>> chunks) {
	}

	public static void main(final String[] args) throws IOException {
		if (args.length != 3) {
			throw new IllegalArgumentException("Usage: WorldgenDumpComparator <vanilla> <vanilla-control> <modded>");
		}

		Dump vanilla = read(Path.of(args[0]));
		Dump control = read(Path.of(args[1]));
		Dump modded = read(Path.of(args[2]));

		List<String> problems = new ArrayList<>();
		expectPatched(vanilla, false, problems);
		expectPatched(control, false, problems);
		expectPatched(modded, true, problems);
		if (!vanilla.header().get("seed").equals(modded.header().get("seed")) || !vanilla.header().get("seed").equals(control.header().get("seed"))) {
			problems.add("the three runs used different seeds: " + vanilla.header() + " / " + control.header() + " / " + modded.header());
		}

		boolean controlOk = compare("vanilla vs vanilla (control)", vanilla, control, problems);
		boolean moddedOk = compare("vanilla vs RNG Optimizer", vanilla, modded, problems);

		if (!problems.isEmpty() || !controlOk || !moddedOk) {
			System.out.println();
			problems.forEach(p -> System.out.println("PROBLEM: " + p));
			if (!controlOk) {
				System.out.println("Vanilla is not deterministic with these settings: the comparison with the mod cannot be trusted.");
			}

			System.exit(1);
		}

		System.out.println();
		System.out.println("OK: world generation with RNG Optimizer is identical to vanilla (seed " + vanilla.header().get("seed") + ").");
	}

	private static void expectPatched(final Dump dump, final boolean expected, final List<String> problems) {
		if (!String.valueOf(expected).equals(dump.header().get("patched"))) {
			problems.add(dump.path() + " should have been generated with mixins " + (expected ? "applied" : "disabled") + ", header: " + dump.header());
		}
	}

	private static boolean compare(final String title, final Dump expected, final Dump actual, final List<String> problems) {
		Map<String, Integer> mismatchesByCategory = new TreeMap<>();
		List<String> examples = new ArrayList<>();
		for (Map.Entry<String, Map<String, String>> chunk : expected.chunks().entrySet()) {
			Map<String, String> other = actual.chunks().get(chunk.getKey());
			if (other == null) {
				problems.add(title + ": chunk " + chunk.getKey() + " missing from " + actual.path());
				continue;
			}

			for (Map.Entry<String, String> category : chunk.getValue().entrySet()) {
				if (!category.getValue().equals(other.get(category.getKey()))) {
					mismatchesByCategory.merge(category.getKey(), 1, Integer::sum);
					if (examples.size() < MAX_REPORTED) {
						examples.add(chunk.getKey() + " " + category.getKey());
					}
				}
			}
		}

		if (actual.chunks().size() != expected.chunks().size()) {
			problems.add(title + ": " + expected.chunks().size() + " chunks vs " + actual.chunks().size());
		}

		System.out.println("== " + title + ": " + expected.chunks().size() + " chunks compared");
		if (mismatchesByCategory.isEmpty()) {
			System.out.println("   identical (blocks, biomes, block entities, structures, entities)");
			return true;
		}

		mismatchesByCategory.forEach((category, count) -> System.out.println("   " + category + ": " + count + " chunk(s) differ"));
		examples.forEach(example -> System.out.println("   e.g. " + example));
		return false;
	}

	private static Dump read(final Path path) throws IOException {
		Map<String, String> header = new LinkedHashMap<>();
		Map<String, Map<String, String>> chunks = new LinkedHashMap<>();
		for (String line : Files.readAllLines(path)) {
			if (line.startsWith("# ")) {
				for (String part : line.substring(2).split(" ")) {
					String[] kv = part.split("=", 2);
					header.put(kv[0], kv[1]);
				}

				continue;
			}

			String[] parts = line.split(" ");
			Map<String, String> categories = new LinkedHashMap<>();
			for (int i = 3; i < parts.length; i++) {
				String[] kv = parts[i].split("=", 2);
				categories.put(kv[0], kv[1]);
			}

			chunks.put(parts[0] + " " + parts[1] + " " + parts[2], categories);
		}

		if (chunks.isEmpty()) {
			throw new IllegalStateException(path + " contains no chunks");
		}

		return new Dump(path, header, chunks);
	}
}
