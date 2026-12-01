# 汇率计算器 R8 规则
#
# 项目没有反射、没有序列化框架，Compose / OkHttp / 协程都自带 consumer 规则，
# 这里只处理可选的依赖告警与崩溃堆栈的可读性。

-dontwarn okhttp3.**
-dontwarn okio.**

# 保留行号，配合构建产出的 mapping.txt 才能把混淆后的堆栈还原到源码位置
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
