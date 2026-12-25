package io.github.dogbone0714.freshness.mcp;

import io.github.dogbone0714.freshness.FreshnessService;
import io.github.dogbone0714.freshness.link.LinkCheckScheduler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 只有在安裝並啟用官方 MCP Server 插件時才註冊工具。條件必須寫成字串類別名稱：
 * 沒有 MCP Server 時，執行環境中不存在該 API 類別。
 */
@Configuration
@ConditionalOnClass(name = "run.halo.mcpserver.api.McpToolProvider")
public class McpToolConfiguration {

    @Bean
    FreshnessMcpToolProvider freshnessMcpToolProvider(FreshnessService service, LinkCheckScheduler scheduler) {
        return new FreshnessMcpToolProvider(service, scheduler);
    }
}
