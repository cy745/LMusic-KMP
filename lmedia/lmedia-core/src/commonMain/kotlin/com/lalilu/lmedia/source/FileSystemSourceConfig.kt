package com.lalilu.lmedia.source

import kotlinx.serialization.Serializable

/** 文件系统数据源的持久化配置。目录使用 FileKit bookmark 保存跨启动访问凭据。 */
@Serializable
data class FileSystemSourceConfig(
    val directoryBookmark: String = "",
    // 桌面端保留可读路径，另存 macOS 等平台的二进制访问凭据。
    val bookmarkBase64: String = "",
)
