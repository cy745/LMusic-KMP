# lmedia-content

媒体目录与音频缓存的共享实现。接口、接入规则和限制见[内容访问与缓存](../../docs/architecture/content-access-cache.md)。

- `CatalogCache`：目录/展示元数据原子提交，显式 Complete/Partial 与刷新代次。
- `RangeContentCache`：稳定身份与内容版本隔离，有界范围读取、磁盘校验、并发去重和活动句柄保护。
- `HttpRangeReader`：缓存缺失时才解析 URL/凭据，严格验证 HTTP Range 和内容版本。
- `SourceContentLibrary`：现有来源兼容桥；未声明缓存身份的来源不猜测缓存键。

每个磁盘根目录必须只有一个宿主实例；磁盘操作注入 IO dispatcher。持有 ContentHandle 的调用方必须关闭句柄。来源回调必须提供自己的超时、取消支持和启用/账户状态校验。

## 验证

```sh
./gradlew :lmedia:lmedia-content:jvmTest :lmedia:lmedia-client:jvmTest --tests '*WebDavSourceTest*' -Plalilu.disable.ios.targets=true
```

[Android 模拟器测试](../../lplayer/playback-core/README.md)中的 `ContentCacheDeviceTest` 使用本地 HTTP 服务、生成的音频和临时目录。真实 WebDAV 服务的测试配置见[测试指南](../../docs/testing-guide.md)。
