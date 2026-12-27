package com.example.trading.scheduler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-182: the sector-reversal engine was deleted on 2026-09-03 and its rows were to be kept, because
 * its negative IC is the evidence for the removal (SPEC §25.1, §39.3). A 60-day cleanup arm went on
 * pruning them anyway and had emptied the table by 4 Nov 2026. The record is now kept by
 * construction: no cleanup class may refer to it.
 */
class SectorReversalRecordGuardTest {

    private static List<Path> sources() throws IOException {
        try (Stream<Path> s = Files.walk(Path.of("src/main/java"))) {
            return s.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    @Test
    @DisplayName("No cleanup class refers to the sector-reversal record")
    void noCleanupArm() throws IOException {
        for (Path p : sources()) {
            String name = p.getFileName().toString();
            if (!name.contains("Cleanup")) continue;
            String text = Files.readString(p);
            assertThat(text).as(name)
                    .doesNotContain("SectorReversalRepository")
                    .doesNotContain("sector_reversal_signals")
                    .doesNotContain("SectorReversal");
        }
    }

    @Test
    @DisplayName("There is no retention setting for the sector-reversal record")
    void noRetentionProperty() {
        assertThat(Arrays.stream(DataCleanupConfig.class.getDeclaredFields()).map(Field::getName))
                .noneMatch(n -> n.toLowerCase().contains("sectorreversal"));
    }

    @Test
    @DisplayName("The repository offers no bulk delete of the record")
    void noBulkDelete() throws IOException {
        String repo = Files.readString(Path.of(
                "src/main/java/com/example/trading/persistence/SectorReversalRepository.java"));
        assertThat(repo).doesNotContain("deleteByCreatedAtBefore").doesNotContain("DELETE FROM");
    }

    @Test
    @DisplayName("application.yml carries no retention key for it")
    void noYmlKey() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/application.yml")))
                .doesNotContain("sector-reversal-retention-days");
    }
}
