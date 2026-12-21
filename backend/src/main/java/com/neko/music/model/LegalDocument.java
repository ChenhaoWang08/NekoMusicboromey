/*
 * NekoMusic
 * Copyright (C) 2026 NekoMusic contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.neko.music.model;

/**
 * 一条法律文档译文及其文档级元信息。
 *
 * <p>隐私政策与用户协议都按 {@code type + locale} 存储；同一类型下所有语言的发布日期、
 * 更新日期与生效日期由文档级元信息统一维护。</p>
 */
public record LegalDocument(
        String type,
        String locale,
        String title,
        String summary,
        String publishedAt,
        String updatedAt,
        String effectiveAt,
        String content,
        String contentHash,
        String modifiedAt
) {
    public static final String TYPE_PRIVACY_POLICY = "privacy_policy";
    public static final String TYPE_USER_AGREEMENT = "user_agreement";

    public static boolean isSupportedType(String type) {
        return TYPE_PRIVACY_POLICY.equals(type) || TYPE_USER_AGREEMENT.equals(type);
    }
}
