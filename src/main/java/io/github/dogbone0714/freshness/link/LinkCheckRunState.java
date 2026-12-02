package io.github.dogbone0714.freshness.link;

/**
 * 整批（排程或手動觸發）連結檢查的執行狀態。
 *
 * @param anchorAt 排程起算時間：尚未執行過時，從此時間計算下一次執行
 * @param lastRunAt 上次開始執行時間（ISO-8601）
 * @param lastFinishedAt 上次完成時間
 * @param trigger 觸發方式：schedule / manual
 * @param checkedPosts 檢查的文章數
 * @param postsWithBroken 含失效連結的文章數
 * @param brokenLinks 失效連結總數
 * @param warnLinks 待人工確認連結總數
 * @param notified 發送通知的文章數
 * @param error 執行失敗時的錯誤訊息
 */
public record LinkCheckRunState(
        String anchorAt,
        String lastRunAt,
        String lastFinishedAt,
        String trigger,
        Integer checkedPosts,
        Integer postsWithBroken,
        Integer brokenLinks,
        Integer warnLinks,
        Integer notified,
        String error) {

    public static LinkCheckRunState anchored(String anchorAt) {
        return new LinkCheckRunState(anchorAt, null, null, null, null, null, null, null, null, null);
    }

    public LinkCheckRunState started(String at, String trigger) {
        return new LinkCheckRunState(anchorAt, at, null, trigger, null, null, null, null, null, null);
    }
}
