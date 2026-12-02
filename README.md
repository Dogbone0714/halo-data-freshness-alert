# 資料時效提醒（Halo 外掛）

政府規定、招生簡章、補助辦法每年都會改。這個外掛讓每篇文章記錄「資料確認日」和「建議複查週期」，過期時自動在文章頂端提醒讀者，並在後台集中列出需要複查的文章、檢查文中的官方連結是否還連得上。

- 適用版本：Halo **2.27.0** 以上
- 外掛名稱：`data-freshness-alert`

## 功能

### 1. 每篇文章的時效設定
在文章編輯器的「設定 → 元數據」中多了三個欄位：

| 欄位 | 說明 |
| --- | --- |
| 資料確認日 | 最後一次核對官方資料的日期 |
| 建議複查週期 | 3 / 6 / 12 / 24 個月、「依分類／全站預設」或「不需要提醒」 |
| 時效提示補充說明 | 取代提示文字中的 `{note}`，例如「請以勞動部勞工保險局最新公告為準。」 |

週期的決定順序：**文章設定 → 分類設定（多個分類取最短）→ 全站預設**。
例如在外掛設定中把「創業」設為 6 個月、「特選」設為 12 個月。

### 2. 讀者端提示
文章超過複查週期時，內容頂端（或底部）自動出現：

> ⚠️ 本文資料整理於 2026/03，已超過 6 個月，請以官方最新公告為準。

- 可選擇「只在過期時」「過期與即將到期時」或「一律顯示」
- 提示文字可自訂，支援變數 `{verifiedDate}` `{verifiedMonth}` `{cycleMonths}` `{nextReviewDate}` `{elapsedMonths}` `{note}`
- 樣式 class 為 `.halo-freshness-notice`（另有 `--expired` / `--due-soon` / `--fresh`），主題可自行覆寫；支援深色模式
- 不需要修改主題，透過 Halo 的文章內容擴充點注入

### 3. 後台「待複查文章」
左側選單「內容 → 待複查文章」：

- 統計：已過期、即將到期、未設定確認日、正常、含失效連結的文章數
- 依狀態分頁篩選、搜尋標題或分類，過期最久的排最前面
- 「標記今天已複查」或指定資料確認日（直接更新文章的資料確認日）
- **官方連結檢查**：擷取文中連結（預設只檢查 `gov.tw`、`edu.tw` 結尾的網域，可自訂），以 HEAD／GET 檢查，結果分成
  - 正常（2xx，含轉址後）
  - 待人工確認（401/403/405/429，或 SSL 憑證鏈不完整——台灣政府網站常見，瀏覽器通常仍可開啟）
  - 失效（404、5xx、找不到主機、逾時）
- 可一鍵檢查目前清單所有文章的連結；報告保存在 ConfigMap `data-freshness-alert-link-reports`，不會修改文章
- 後台文章列表也會顯示每篇文章的「資料確認日」

### 權限
在「用戶 → 角色」中可指派：
- **待複查文章查看**：檢視清單與連結報告
- **待複查文章管理**：標記已複查、執行連結檢查

## 外掛設定
| 群組 | 設定 |
| --- | --- |
| 基本設定 | 啟用提示、預設週期（月）、未填確認日時是否以發布時間代替、即將到期提前天數、時區 |
| 讀者端提示 | 顯示時機、位置、三種提示文字、預設補充說明 |
| 分類週期 | 依分類指定週期 |
| 連結檢查 | 是否只檢查官方網域、官方網域清單、逾時秒數 |

## 開發

需要 JDK 21、Node.js 20+、pnpm。

```bash
./gradlew build
```

產出的外掛位於 `build/libs/`，在 Halo 後台「插件 → 安裝」上傳即可。若已安裝過，請用「升級」上傳新版，Halo 才會重新載入後台 UI。

本機開發可用 `./gradlew haloServer`（由 `run.halo.plugin.devtools` 提供）啟動 Halo 2.27.0。

### API
前綴：`/apis/console.api.freshness.dogbone0714.github.io/v1alpha1`

| 方法 | 路徑 | 說明 |
| --- | --- | --- |
| GET | `/posts` | 所有文章的時效狀態與連結檢查摘要 |
| POST | `/posts/{name}/mark-reviewed` | 標記已複查，body 可帶 `{"date":"2026-12-01"}`，省略則為今天 |
| POST | `/posts/{name}/check-links` | 檢查文中連結並保存報告 |
| GET | `/posts/{name}/link-report` | 取得上次的連結檢查報告 |

### 專案結構
```
src/main/java/.../freshness/
  FreshnessEvaluator        計算狀態（文章 > 分類 > 預設）
  FreshnessPostContentHandler 讀者端插入提示
  FreshnessHeadProcessor    注入提示樣式
  FreshnessEndpoint/Service 後台 API
  link/                     連結擷取、檢查、報告保存
src/main/resources/extensions/
  annotation-setting.yaml   文章元數據欄位
  settings.yaml             外掛設定表單
  role-templates.yaml       權限
ui/src/                     後台頁面（Vue 3）
```
