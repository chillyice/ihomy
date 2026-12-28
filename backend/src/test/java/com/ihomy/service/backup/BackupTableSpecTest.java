package com.ihomy.service.backup;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BackupTableSpecTest {
    @Test
    void familyPackageExcludesPrivateDiariesAndAssistantData() {
        assertThat(BackupTableSpec.familyFilter("content_diary", Set.of("family_id")).where())
                .contains("visibility` <> 'PRIVATE'");
        assertThat(BackupTableSpec.familyFilter("content_comment", Set.of("family_id")).where())
                .contains("NOT EXISTS", "d.visibility = 'PRIVATE'");
        for (String table : Set.of("sys_ai_conversation", "sys_ai_message", "sys_ai_action")) {
            assertThat(BackupTableSpec.familyFilter(table, Set.of("family_id"))).isNull();
        }
    }


    @Test
    void contentPrefixClassification() {
        assertThat(BackupTableSpec.isContentTable("content_photo")).isTrue();
        assertThat(BackupTableSpec.isContentTable("report_weather")).isTrue();
        assertThat(BackupTableSpec.isContentTable("game_info")).isTrue();
        assertThat(BackupTableSpec.isContentTable("family_book_record")).isFalse();
        assertThat(BackupTableSpec.isContentTable("sys_user")).isFalse();
    }

    @Test
    void restoreItemTablesWithoutOldReceiptsOrUndoPayloads() {
        String table = "family_item_operation";
        assertThat(BackupTableSpec.includeInDump(table, BackupKind.FULL)).isTrue();
        assertThat(BackupTableSpec.includeInDump(table, BackupKind.CONTENT)).isFalse();
        assertThat(BackupTableSpec.schemaOnly(table)).isTrue();
        assertThat(BackupTableSpec.schemaOnly("family_item")).isFalse();
        assertThat(BackupTableSpec.familyFilter(table, Set.of("family_id")))
                .isEqualTo(new BackupTableSpec.FamilyFilter("1 = 0", 0));
    }

    @Test
    void collectOnlyAttachedPlanImages() {
        Set<String> refs = new java.util.LinkedHashSet<>();
        String file = "/files/item-media/17_21/1711188_03f6c970-dfd4-4db8-a8fa-118936634745.png";
        BackupDumpWriter.collectFileRefs(file, false, 17L, refs);
        BackupDumpWriter.collectPlanImages("{broken", refs);
        assertThat(refs).isEmpty();
        BackupDumpWriter.collectPlanImages("{\"-1\":{\"imageUrl\":\"" + file + "\"},"
                + "\"0\":{\"imageUrl\":\"/files/files/202607/110_底图.jpg\"},"
                + "\"2\":{\"imageUrl\":\"/files/files/202608/../outside.png\"},"
                + "\"unknown\":{\"imageUrl\":\"/files/files/202607/unrelated.jpg\"}}", refs);
        assertThat(refs).containsExactlyInAnyOrder(file.substring(7), "files/202607/110_底图.jpg");
    }

    @Test
    void tierSelection() {
        assertThat(BackupTableSpec.includeInDump("sys_user", BackupKind.BASIC)).isTrue();
        assertThat(BackupTableSpec.includeInDump("content_photo", BackupKind.BASIC)).isFalse();
        assertThat(BackupTableSpec.includeInDump("content_photo", BackupKind.CONTENT)).isTrue();
        assertThat(BackupTableSpec.includeInDump("sys_user", BackupKind.CONTENT)).isFalse();
        assertThat(BackupTableSpec.includeInDump("family_book_record", BackupKind.FULL)).isTrue();
    }

    @Test
    void operationalTablesNeverDumped() {
        assertThat(BackupTableSpec.includeInDump("sys_backup_job", BackupKind.FULL)).isFalse();
        assertThat(BackupTableSpec.includeInDump("sys_password_reset_token", BackupKind.MIGRATION)).isFalse();
    }

    @Test
    void familyFilterUsesFamilyColumnFirst() {
        var filter = BackupTableSpec.familyFilter("family_book_record", Set.of("id", "family_id"));
        assertThat(filter).isNotNull();
        assertThat(filter.where()).isEqualTo("`family_id` = ?");
        assertThat(filter.params()).isEqualTo(1);
    }

    @Test
    void familyFilterSpecialCases() {
        assertThat(BackupTableSpec.familyFilter("sys_family_info", Set.of("id")).where()).isEqualTo("`id` = ?");
        assertThat(BackupTableSpec.familyFilter("sys_user_pref", Set.of("user_id")).params()).isEqualTo(1);
        assertThat(BackupTableSpec.familyFilter("sys_user_group_member", Set.of("group_id")).params()).isEqualTo(1);
        assertThat(BackupTableSpec.familyFilter("sys_chat_dm_message", Set.of("sender_id", "recipient_id")).params())
                .isEqualTo(2);
    }

    @Test
    void familyExportSkipsGlobalSeedsAndUnrelatedTables() {
        assertThat(BackupTableSpec.familyFilter("sys_role", Set.of("id"))).isNull();
        assertThat(BackupTableSpec.familyFilter("sys_parameter", Set.of("name"))).isNull();
        assertThat(BackupTableSpec.familyFilter("report_system", Set.of("id"))).isNull();
        assertThat(BackupTableSpec.familyFilter("sys_backup_job", Set.of("family_id"))).isNull();
    }
}
