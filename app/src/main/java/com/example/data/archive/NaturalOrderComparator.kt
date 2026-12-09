package com.example.data.archive

object NaturalOrderComparator : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        val left = a.lowercase()
        val right = b.lowercase()
        var i = 0
        var j = 0
        while (i < left.length && j < right.length) {
            val c1 = left[i]
            val c2 = right[j]
            if (c1.isDigit() && c2.isDigit()) {
                var numStart1 = i
                while (numStart1 < left.length && left[numStart1] == '0') numStart1++
                var numEnd1 = i
                while (numEnd1 < left.length && left[numEnd1].isDigit()) numEnd1++

                var numStart2 = j
                while (numStart2 < right.length && right[numStart2] == '0') numStart2++
                var numEnd2 = j
                while (numEnd2 < right.length && right[numEnd2].isDigit()) numEnd2++

                val len1 = numEnd1 - numStart1
                val len2 = numEnd2 - numStart2
                if (len1 != len2) return len1.compareTo(len2)

                for (k in 0 until len1) {
                    val d1 = left[numStart1 + k]
                    val d2 = right[numStart2 + k]
                    if (d1 != d2) return d1.compareTo(d2)
                }

                // If numeric values equal (e.g. "01" vs "1"), shorter zero-padding comes first
                val totalLen1 = numEnd1 - i
                val totalLen2 = numEnd2 - j
                if (totalLen1 != totalLen2) return totalLen1.compareTo(totalLen2)

                i = numEnd1
                j = numEnd2
            } else {
                if (c1 != c2) return c1.compareTo(c2)
                i++
                j++
            }
        }
        return left.length.compareTo(right.length)
    }
}
