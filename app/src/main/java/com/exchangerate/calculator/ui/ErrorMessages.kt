package com.exchangerate.calculator.ui

import androidx.annotation.StringRes
import com.exchangerate.calculator.R
import com.exchangerate.calculator.data.RateErrorKind

/** 失败类型到用户文案的映射；技术细节只留在日志/异常里，不进界面 */
@StringRes
fun RateErrorKind.messageRes(): Int = when (this) {
    RateErrorKind.NETWORK -> R.string.error_network
    RateErrorKind.SERVER -> R.string.error_server
    RateErrorKind.PARSE -> R.string.error_parse
    RateErrorKind.UNKNOWN -> R.string.error_unknown
}
