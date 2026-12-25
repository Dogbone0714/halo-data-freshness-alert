# 資料時效提醒（Halo 外掛）

政府規定、招生簡章、補助辦法每年都會改。這個外掛讓每篇文章記錄「資料確認日」和「建議複查週期」，過期時自動在文章頂端提醒讀者，並在後台集中列出需要複查的文章、檢查文中的官方連結是否還連得上。

- 適用版本：Halo **2.27.0** 以上（已驗證 2.28.1，後台支援 2.28 的深色主題）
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
  - 待人工確認（401/403/405/429、SSL 憑證鏈不完整，或逾時——台灣政府網站常見，瀏覽器通常仍可開啟；逾時多半是網站只允許台灣 IP 或阻擋機房 IP）
  - 失效（404、5xx、找不到主機、連線被拒）
- 可一鍵檢查目前清單所有文章的連結；報告保存在 ConfigMap `data-freshness-alert-link-reports`，不會修改文章
- **排程自動檢查**：預設每週一 03:00（依外掛設定的時區）檢查所有已發布文章，可改為每天、每月 1 日或關閉，範圍也可限定為「已過期與即將到期」
  - 頁面上方顯示自動檢查設定、上次結果（檢查篇數、含失效連結篇數、待確認數）與下次執行時間
  - 「立即檢查全站」在伺服器背景執行，不必停留在頁面
  - 一次檢查一篇文章，避免同時對官方網站送出大量請求
  - 上次執行時間存在 ConfigMap `data-freshness-alert-link-check-state`：Halo 重新啟動不會重跑；停機錯過的排程恢復後只補跑一次
- 後台文章列表也會顯示每篇文章的「資料確認日」

### 4. 失效連結站內通知
排程檢查（以及「立即檢查全站」）發現失效連結時，會發送 Halo 站內通知：

> 文章《行動工商憑證申辦教學》有 2 個新的失效連結
> - 勞動部舊頁面：https://www.mol.gov.tw/…（HTTP 404）

- 預設**只在發現新的失效連結時通知**（與上次檢查相比），同一個壞掉的連結不會每週重複通知；也可改成每次都通知
- 收件者：文章作者（預設開啟），另可指定其他使用者名稱；作者本人不會因同時被指定而收到兩次
- 收件者可在「個人中心 → 通知配置 →『文章出現失效連結』」自行關閉，或在設定好郵件後改收 Email
- 「待複查」只算 403、SSL 等需人工確認的情況，不會觸發通知；單篇手動檢查也不會發送通知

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
| 連結檢查 | 是否只檢查官方網域、官方網域清單、逾時秒數、排程頻率、執行時段、排程檢查範圍 |
| 失效連結通知 | 是否發送、通知時機（只通知新的／每次）、通知文章作者、另外通知的使用者 |

## MCP 工具（讓 Claude 等 AI 呼叫）

搭配 Halo 官方 [MCP Server](https://github.com/halo-dev/plugin-mcp-server) 插件 1.3.0 以上（Halo 2.28 已內建），本插件會自動提供以下工具。未安裝或停用 MCP Server 時，其他功能不受影響。

| 對外工具名稱 | 用途 | 類型 |
| --- | --- | --- |
| `data-freshness-alert__list_posts` | 依時效狀態、關鍵字、是否有失效連結列出文章 | 唯讀 |
| `data-freshness-alert__get_post` | 單篇文章的時效與完整連結報告 | 唯讀 |
| `data-freshness-alert__mark_reviewed` | 更新資料確認日（預設今天，不可為未來日期） | 寫入 |
| `data-freshness-alert__update_review_settings` | 設定複查週期、時效提示補充說明 | 寫入 |
| `data-freshness-alert__check_post_links` | 立即檢查單篇文章的連結 | 寫入報告 |
| `data-freshness-alert__get_link_check_status` | 全站檢查的排程、進度與上次結果 | 唯讀 |
| `data-freshness-alert__run_site_link_check` | 在背景檢查全站（可能發送站內通知） | 寫入報告 |

只想讓 AI 查詢的話，不要勾選寫入類的工具。

設定方式：Halo 後台 → **工具 → MCP 服務** → 編輯存取金鑰，勾選上面的工具並儲存。新工具**不會**自動加入既有金鑰（允許全部工具的金鑰除外）。

同一把金鑰勾選的工具都在同一個 MCP 端點上，AI 可以把多個插件的工具串起來用，例如：

> 「找出過期的文章，檢查連結，幫我更新內容後標記已複查。」→ `list_posts` → `check_post_links` → 內建的 `halo_update_post` → `mark_reviewed`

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
| GET | `/link-checks/-/status` | 排程設定、上次結果、下次執行時間 |
| POST | `/link-checks/-/run` | 立即在背景執行全站檢查（202；已在執行中則 409） |

### 專案結構
```
src/main/java/.../freshness/
  FreshnessEvaluator        計算狀態（文章 > 分類 > 預設）
  FreshnessPostContentHandler 讀者端插入提示
  FreshnessHeadProcessor    注入提示樣式
  FreshnessEndpoint/Service 後台 API
  mcp/                      MCP 工具
  link/                     連結擷取、檢查、報告保存、排程（LinkCheckScheduler）、通知（BrokenLinkNotifier）
src/main/resources/extensions/
  annotation-setting.yaml   文章元數據欄位
  settings.yaml             外掛設定表單
  role-templates.yaml       權限
  notification.yaml         通知類型與通知範本
ui/src/                     後台頁面（Vue 3）
```
