import { definePlugin } from "@halo-dev/ui-shared";
import { IconHistoryLine } from "@halo-dev/components";
import { markRaw } from "vue";
import FreshnessReview from "./views/FreshnessReview.vue";
import PostFreshnessField from "./components/PostFreshnessField.vue";

export default definePlugin({
  components: {},
  routes: [
    {
      parentName: "Root",
      route: {
        path: "/data-freshness",
        name: "DataFreshnessReview",
        component: FreshnessReview,
        meta: {
          title: "待複查文章",
          searchable: true,
          permissions: ["plugin:data-freshness-alert:view"],
          menu: {
            name: "待複查文章",
            group: "content",
            icon: markRaw(IconHistoryLine),
            priority: 10,
          },
        },
      },
    },
  ],
  extensionPoints: {
    // 在後台文章列表顯示「資料確認日」
    "post:list-item:field:create": (post) => [
      {
        priority: 45,
        position: "end",
        component: markRaw(PostFreshnessField),
        props: { post },
      },
    ],
  },
});
