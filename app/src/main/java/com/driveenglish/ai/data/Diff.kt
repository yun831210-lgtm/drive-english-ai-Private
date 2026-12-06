package com.driveenglish.ai.data

/** 단어 단위 비교. 결과의 Boolean 이 true 면 "바뀐 단어" (내 문장에서는 틀린 단어, 교정 문장에서는 고친 단어). */
fun wordDiff(mine: String, fixed: String): Pair<List<Pair<String, Boolean>>, List<Pair<String, Boolean>>> {
    val a = mine.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val b = fixed.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9']"), "")
    val dp = Array(a.size + 1) { IntArray(b.size + 1) }
    for (i in a.indices.reversed()) for (j in b.indices.reversed())
        dp[i][j] = if (norm(a[i]) == norm(b[j])) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
    val keepA = BooleanArray(a.size); val keepB = BooleanArray(b.size)
    var i = 0; var j = 0
    while (i < a.size && j < b.size) {
        when {
            norm(a[i]) == norm(b[j]) -> { keepA[i] = true; keepB[j] = true; i++; j++ }
            dp[i + 1][j] >= dp[i][j + 1] -> i++
            else -> j++
        }
    }
    return a.mapIndexed { k, w -> w to !keepA[k] } to b.mapIndexed { k, w -> w to !keepB[k] }
}
