/*
 * Copyright (c) 2026 lalilu. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:Suppress("unused", "UNUSED_PARAMETER")

package androidx.room3

import kotlin.reflect.KClass

/**
 * mingwX64 上的 `androidx.room3` 空实现。
 *
 * `androidx.room3` 与 `androidx.sqlite` 都没有 Windows 原生产品（见
 * `docs/desktop-native-migration.md` 第二十四节）。为了让整套源码能在 mingwX64 上编译，
 * 这里提供注解与基类的桩：**注解不产生任何代码**（本来也要靠 KSP 生成，而 KSP 不支持 mingw），
 * 真正的实现在 `composeApp` 的 `InMemoryLMusicDatabase` 里。
 */

@Target(AnnotationTarget.CLASS)
annotation class Entity(
    val tableName: String = "",
    val indices: Array<Index> = [],
    val primaryKeys: Array<String> = [],
    val inheritSuperIndices: Boolean = false,
    val ignoredColumns: Array<String> = [],
)

@Target(AnnotationTarget.CLASS)
annotation class Index(val value: Array<String> = [], val unique: Boolean = false)

@Target(AnnotationTarget.CLASS)
annotation class Dao

@Target(AnnotationTarget.FUNCTION)
annotation class Query(val value: String)

@Target(AnnotationTarget.FUNCTION)
annotation class Insert(val onConflict: Int = OnConflictStrategy.ABORT)

@Target(AnnotationTarget.FUNCTION)
annotation class Update(val onConflict: Int = OnConflictStrategy.ABORT, val entity: KClass<*> = Any::class)

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
annotation class Delete(val entity: KClass<*> = Any::class)

@Target(AnnotationTarget.FUNCTION)
annotation class Transaction

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER)
annotation class PrimaryKey(val autoGenerate: Boolean = false)

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.CLASS)
annotation class ColumnInfo(val name: String = "", val defaultValue: String = "")

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER)
annotation class Embedded(val prefix: String = "")

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.CLASS)
annotation class Relation(
    val parentColumn: String,
    val entityColumn: String,
    val entity: KClass<*> = Any::class,
    val associateBy: Junction = Junction(),
)

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.CLASS)
annotation class Junction(vararg val value: KClass<*>)

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.FUNCTION)
annotation class TypeConverter

@Target(AnnotationTarget.CLASS, AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION)
annotation class TypeConverters(vararg val value: KClass<*>)

@Target(AnnotationTarget.CLASS)
annotation class Database(
    val version: Int = 1,
    val entities: Array<KClass<*>> = [],
    val exportSchema: Boolean = true,
)

@Target(AnnotationTarget.CLASS)
annotation class ConstructedBy(val value: KClass<*>)

@Target(AnnotationTarget.CLASS)
annotation class DaoReturnTypeConverters(vararg val value: KClass<*>)

/** Room 用 `@IntDef` 表达，这里退化成常量。 */
/** 用于把查询结果的 map 形式映射到列（@MapColumn）。 */
@Target(AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.TYPE, AnnotationTarget.FUNCTION)
annotation class MapColumn(
    val columnName: String = "",
    val keyColumnName: String = "",
)
object OnConflictStrategy {
    const val ABORT = 0
    const val REPLACE = 1
    const val IGNORE = 2
    const val FAIL = 3
    const val ROLLBACK = 4
}
