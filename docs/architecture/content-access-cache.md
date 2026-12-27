# 内容访问与缓存

[lmedia-content](../../lmedia/lmedia-content/README.md) 管理内容身份、按范围读取和缓存。播放端决定当前歌曲、预加载对象及展示给用户的缓冲进度。

## 接口与所有权

| 接口 | 负责什么 | 明确不负责什么 |
| --- | --- | --- |
| `ContentDescriptor` | MediaKey、账户/服务器/根目录范围、内容版本、总长度、HTTP 校验信息 | URL、密码、签名地址、播放队列 |
| `ContentHandle` | 有界字节读取、实际缓存区间、当前位置之后的连续缓存终点、释放句柄 | 时间进度换算、曲目导航、播放意图 |
| `RangeReader` / `HttpRangeReader` | 缺失范围读取、获取最新连接信息、验证响应 | 持久化凭据、决定何时切歌 |
| `RangeContentCache` | 读穿缓存、区间校验、并发去重、活动句柄保护、容量淘汰 | 预选下一首、全曲预下载、系统音频缓冲 |
| `CacheStorage` / `FileCacheStorage` | 同目录临时文件和原子替换、磁盘读取 | 跨进程写入仲裁、浏览器存储后端 |
| `CatalogCache` | 目录及展示元数据、完整/部分结果提交、刷新代次、停用后的可见列表 | 来源认证、原始网络地址、数据库关系重建 |
| `SourceContentLibrary` | 将现有来源的身份/就绪/启用状态接入通用层 | 替代现有 MediaSourceBindingRepository 或 Room |

每个缓存根目录同一时刻只能由一个宿主拥有。调用者负责关闭句柄。

```mermaid
classDiagram
  class ContentHandle {
    <<interface>>
    +read(offset, length)
    +cachedSpans()
    +cachedEndFrom(offset)
    +close()
  }
  class RangeReader {
    <<interface>>
    +read(descriptor, offset, length)
  }
  class CacheStorage {
    <<interface>>
    +read(name)
    +writeAtomic(name, bytes)
  }
  class RangeContentCache
  class HttpRangeReader
  class FileCacheStorage
  class CatalogCache
  class SourceContentLibrary
  class CachedContentDataSource
  RangeContentCache ..> ContentHandle : 创建并保护活动内容
  RangeContentCache --> RangeReader : 仅请求缺失区间
  RangeContentCache --> CacheStorage : 字节和索引
  HttpRangeReader ..|> RangeReader
  FileCacheStorage ..|> CacheStorage
  CatalogCache --> CacheStorage : 目录和展示元数据
  SourceContentLibrary --> CatalogCache
  HttpRangeReader --> SourceContentLibrary : 兼容桥按需解析来源
  CachedContentDataSource --> ContentHandle : Media3 读取
```

这里 `HttpRangeReader` 到 `SourceContentLibrary` 是调用方注入的回调关系，HTTP 实现本身不硬依赖来源桥。

## 缓存优先的真实执行顺序

```mermaid
sequenceDiagram
  participant UI as 调用方
  participant Catalog as CatalogCache
  participant Engine as Media3 DataSource
  participant Cache as RangeContentCache
  participant Disk as FileCacheStorage
  participant Source as 来源与HTTP
  UI->>Catalog: 读取已启用范围下的缓存目录
  Catalog-->>UI: 标题/专辑等元数据及内容描述
  UI->>Engine: 播放不透明的进程内内容URI
  Engine->>Cache: read(offset, length)
  Cache->>Disk: 校验所需区间的字节与摘要
  alt 缓存命中
    Disk-->>Cache: 已持久化的字节
  else 存在缺口
    Cache->>Source: 按当前范围解析来源，获取缺失区间
    Source-->>Cache: 验证过的响应
    Cache->>Disk: 先提交字节，再原子提交区间索引
  end
  Cache-->>Engine: 返回当前所需字节
```

离线完整缓存读取不会先等待来源就绪。部分缓存允许读取已覆盖区间；遇到真实缺口才尝试联网，失败时如实报告，不把缺口当作 EOF 或有效静音。

## 关键规则

- **身份与连接分开。** 同来源歌曲使用 MediaKey；账户/服务器/根目录切换产生不同 scope，内容替换产生不同 revision。新签名 URL、密码刷新不会凭空生成新的同曲缓存。WebDAV 使用强 ETag，缺失时采用修改时间与长度；如果两者都没有则不接入持久范围缓存。修改时间的精度仍受服务器约束。
- **响应必须自洽。** HTTP 校验状态码、Content-Range 起止/总长、表示编码、ETag 或 Last-Modified、实际字节数；发出条件请求。服务器忽略 Range、截断、超长、返回其他版本时不写入缓存。普通 200 仅在请求正好是完整小文件时允许。
- **定位优先。** 拖动后前台读取直接请求新位置所缺的范围，之前的缺口交给后台补齐。
- **实际落盘才算缓存。** 分片带 SHA-256 摘要；完整写入并原子替换后才登记索引。启动时清理中断写入与无索引片段，坏片段作为缺失重新获取。原子替换保证可见性，不宣称所有平台都提供掉电后的 fsync 持久性。
- **不同歌曲的网络请求不互相锁住。** 同一内容串行合并重复缺口请求，跨曲目只共享很短的存储锁。取消读取不发布未完成区间；停用/切换账户后不接受原请求的字节。
- **缓存不是播放的硬依赖。** 写盘 IO 错误时仍可返回已校验的网络字节，不伪造覆盖信息。读盘/目录读取错误保留为错误，不将其当成成功空目录。
- **容量淘汰。** 活动句柄保护正在使用的内容，释放后才允许淘汰。目录与音频分开保存。
- **目录刷新。** 部分结果（`Partial`）不能覆盖整份目录。只有完整结果（`Complete`）才能用于判断哪些旧条目已消失。
- **连续范围。** `cachedEndFrom(offset)` 只返回覆盖当前位置的连续区间终点。播放器还需根据解码和缓冲状态确定可播放时间。

## 当前歌曲整曲补齐

[PlaybackCacheFiller](../../lmedia/lmedia-content/src/commonMain/kotlin/com/lalilu/lmedia/content/PlaybackCacheFiller.kt) 属于通用内容模块，只持有当前歌曲的内容描述符及选择版本，不拥有播放队列。播放端通知当前 URI 的变化；手动切换和自然衔接都使用同一入口。选择版本用于识别快速清空后重新选择同一文件，避免 StateFlow 合并相同值后遗失任务归属。

| 工作 | 调度规则 |
|---|---|
| 解码器读取（含拖动） | 最高优先级，可取消当前后台网络块；缓存命中仍复用现有字节 |
| 当前整曲补齐 | 从最近读取位置往后补齐，再回绕填缺；只运行当前歌曲任务 |
| 下一首准备（Android） | 当前完整性校验通过后才放入原生候选窗口；不启动下一首整曲补齐任务 |
| 候选变为当前项 | 取消旧补齐任务，按新当前歌曲策略继续补齐 |

前台读取和后台补齐复用同一份范围缓存。只有完整覆盖并通过校验才算补齐。后台任务失败不会直接触发跳歌。Android 的候选切换和失效规则见[无缝衔接与预加载](gapless-preloading.md)。
