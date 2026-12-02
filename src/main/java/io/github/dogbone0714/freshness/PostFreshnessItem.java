package io.github.dogbone0714.freshness;

import io.github.dogbone0714.freshness.link.LinkReport;
import java.time.Instant;
import java.util.List;

/**
 * 後台「待複查文章」清單中的一列。
 */
public record PostFreshnessItem(
        String name,
        String title,
        String permalink,
        boolean published,
        String visible,
        Instant publishTime,
        List<String> categories,
        FreshnessResult freshness,
        LinkReport linkReport) {}
