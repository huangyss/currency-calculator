package com.exchangerate.calculator.data

import androidx.annotation.RawRes
import com.exchangerate.calculator.R

/**
 * 一条开源许可：组件名、许可名称、全文资源。
 *
 * 全文放在 res/raw 而不是字符串资源里：Apache 2.0 正文有十几 KB，
 * 塞进 strings.xml 既难维护，也会让所有界面重复携带这份文本。
 */
data class LicenseEntry(
    val name: String,
    val licenseName: String,
    @RawRes val fullTextRes: Int
)

/**
 * 应用自身与依赖的许可清单，顺序即界面展示顺序。
 *
 * 与 `releaseRuntimeClasspath` 实际依赖对齐：Kotlin 与 kotlinx.coroutines 是两个
 * 独立项目，分开列；Okio 是 OkHttp 的运行时依赖，也一并列出。
 * AndroidX 传递依赖（annotation / collection 等）统一归到 AndroidX 一条。
 */
object LicenseCatalog {
    val all: List<LicenseEntry> = listOf(
        LicenseEntry("汇率计算器", "MIT License", R.raw.license_mit),
        LicenseEntry("Kotlin", "Apache License 2.0", R.raw.license_apache_2_0),
        LicenseEntry("Kotlin Coroutines", "Apache License 2.0", R.raw.license_apache_2_0),
        LicenseEntry("Jetpack Compose", "Apache License 2.0", R.raw.license_apache_2_0),
        LicenseEntry("Material 3", "Apache License 2.0", R.raw.license_apache_2_0),
        LicenseEntry(
            "AndroidX（Core / Activity / Lifecycle / Annotation / Collection）",
            "Apache License 2.0",
            R.raw.license_apache_2_0
        ),
        LicenseEntry("OkHttp", "Apache License 2.0", R.raw.license_apache_2_0),
        LicenseEntry("Okio", "Apache License 2.0", R.raw.license_apache_2_0)
    )
}
