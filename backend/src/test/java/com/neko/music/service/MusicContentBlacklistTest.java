package com.neko.music.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MusicContentBlacklistTest {

    @Test
    void matchesTitleSubstringIgnoringCase() {
        assertTrue(MusicContentBlacklist.match(
                List.of("Angle Grinder"), "ANGLE GRINDER (Live)", "", "").isPresent());
        assertTrue(MusicContentBlacklist.match(
                List.of("angle grinder"), "Angle Grinder", "", "").isPresent());
    }

    @Test
    void matchesArtistAndAlbumToo() {
        assertTrue(MusicContentBlacklist.match(
                List.of("Angle Grinder"), "晴天", "Angle Grinder", "").isPresent());
        assertTrue(MusicContentBlacklist.match(
                List.of("Angle Grinder"), "晴天", "", "Angle Grinder Tribute").isPresent());
    }

    @Test
    void normalizesFullWidthSpacesAndTraditionalChinese() {
        assertTrue(MusicContentBlacklist.match(
                List.of("ＡＮＧＬＥ　ＧＲＩＮＤＥＲ"), "angle grinder", "", "").isPresent());
        assertTrue(MusicContentBlacklist.match(
                List.of("說謊"), "说谎", "", "").isPresent());
    }

    @Test
    void blankKeywordsAreIgnoredAndEmptyListNeverBlocks() {
        assertFalse(MusicContentBlacklist.match(List.of(), "Angle Grinder", "", "").isPresent());
        assertFalse(MusicContentBlacklist.match(List.of(" ", "\t"), "Angle Grinder", "", "").isPresent());
        assertFalse(MusicContentBlacklist.match(
                Arrays.asList((String) null, " "), "Angle Grinder", "", "").isPresent());
    }

    @Test
    void keepsUnrelatedContent() {
        assertFalse(MusicContentBlacklist.match(
                List.of("Angle Grinder"), "晴天", "周杰伦", "叶惠美").isPresent());
    }
}
