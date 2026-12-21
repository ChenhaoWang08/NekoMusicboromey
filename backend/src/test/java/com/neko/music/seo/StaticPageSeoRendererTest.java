package com.neko.music.seo;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class StaticPageSeoRendererTest {

    @Test
    void homepageSeoHtmlContainsSearchEngineVerificationMetas() {
        String html = StaticPageSeoRenderer.create()
                .render("/", "https://music.example.com/");

        assertTrue(html.contains(
                "<meta name=\"google-site-verification\" content=\"kFmS8k6LwS5nAd0AkIPZiVOZWBVyMbMURd4xmLFMSn4\">"));
        assertTrue(html.contains(
                "<meta name=\"msvalidate.01\" content=\"D8558F3D52699B60E489A1D52F332998\">"));
    }

    @Test
    void lxmusicLandingPageTargetsLxMusicAndLxmcKeywords() {
        assertTrue(StaticPageSeoRenderer.isStaticPage("/lxmusic"));

        String html = StaticPageSeoRenderer.create()
                .render("/lxmusic", "https://music.example.com/");

        assertTrue(html.contains("<title>落雪音乐 LX Music 歌单导入 - LXMC 文件迁移"));
        assertTrue(html.contains("name=\"keywords\" content=\"落雪音乐"));
        assertTrue(html.contains("LXMC / .lxmc"));
        assertTrue(html.contains("https://music.example.com/lxmusic"));
        assertTrue(html.contains("\"@type\":\"HowTo\""));
        assertTrue(html.contains("\"@type\":\"FAQPage\""));
        assertTrue(html.contains("/playlists?import=lxmc"));
    }

    @Test
    void toolsLandingPageProvidesCrawlableAppHowToAndFaqContent() {
        assertTrue(StaticPageSeoRenderer.isStaticPage("/tools-lyr"));

        String html = StaticPageSeoRenderer.create()
                .render("/tools-lyr", "https://music.example.com/");

        assertTrue(html.contains("<title>逐字歌词制作工具 - LRC/NEKO 在线打轴与下载"));
        assertTrue(html.contains("name=\"keywords\" content=\"逐字歌词"));
        assertTrue(html.contains("音频与歌词不上传服务器"));
        assertTrue(html.contains("https://music.example.com/tools-lyr"));
        assertTrue(html.contains("\"@type\":\"WebApplication\""));
        assertTrue(html.contains("\"@type\":\"HowTo\""));
        assertTrue(html.contains("\"@type\":\"FAQPage\""));
        assertTrue(html.contains("逐字歌词工具 Lyrics Tool"));
    }

    @Test
    void legalPagesRenderStaticSummaryWhenDatabaseUnavailable() {
        assertTrue(StaticPageSeoRenderer.isStaticPage("/privacy"));
        assertTrue(StaticPageSeoRenderer.isStaticPage("/terms"));

        String privacy = StaticPageSeoRenderer.create()
                .render("/privacy", "https://music.example.com/");
        assertTrue(privacy.contains("<title>隐私政策 - Neko歌姬计划</title>"));
        assertTrue(privacy.contains("本页概述 Neko歌姬计划如何收集、使用与保护用户信息"));

        String terms = StaticPageSeoRenderer.create()
                .render("/terms", "https://music.example.com/");
        assertTrue(terms.contains("<title>用户协议 - Neko歌姬计划</title>"));
        assertTrue(terms.contains("Neko歌姬计划提供音乐搜索、播放、收藏、歌单与客户端等服务"));
    }

    @Test
    void markdownSectionsStripInlineMarkdownAndKeepListItems() {
        var sections = StaticPageSeoRenderer.markdownSections("""
                ## 一、测试章节

                包含 **加粗** 与 [链接](https://example.com)。

                - 第一项
                - 第二项
                """);
        org.junit.jupiter.api.Assertions.assertEquals(1, sections.size());
        org.junit.jupiter.api.Assertions.assertEquals("一、测试章节", sections.get(0).heading());
        assertTrue(sections.get(0).paragraphs().get(0).contains("包含 加粗 与 链接"));
        org.junit.jupiter.api.Assertions.assertEquals(
                java.util.List.of("第一项", "第二项"), sections.get(0).bullets());
    }
}
