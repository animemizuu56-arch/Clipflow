# Hanya kode ClipFlow sendiri yang diacak; pustaka dibiarkan utuh supaya ekspor tidak rusak.
-keep class !com.affm.clipflow.** { *; }
-keep interface !com.affm.clipflow.** { *; }
-dontwarn **
-repackageclasses 'a'
-allowaccessmodification
