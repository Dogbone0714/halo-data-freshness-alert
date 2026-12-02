package io.github.dogbone0714.freshness;

import org.springframework.stereotype.Component;
import run.halo.app.plugin.BasePlugin;
import run.halo.app.plugin.PluginContext;

/**
 * 資料時效提醒外掛進入點。
 */
@Component
public class DataFreshnessPlugin extends BasePlugin {

    public DataFreshnessPlugin(PluginContext pluginContext) {
        super(pluginContext);
    }
}
