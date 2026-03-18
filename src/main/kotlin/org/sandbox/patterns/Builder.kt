package org.sandbox.patterns

import java.util.Collections
import java.util.EnumMap
import java.util.LinkedHashMap

class AccountSpecification private constructor(
    val sql: String,
    val params: Map<String, Any>
) {

    companion object {
        private const val SELECT_PREFIX = "select * from account ac"
        private const val SELECT_POSTFIX = " order by ac.id desc limit 10"

        @JvmStatic
        fun builder(): Builder = Builder()
    }

    private enum class Filter(val columnExpr: String, val paramName: String) {
        REGION("ac.region", "region"),
        CITY("ac.city", "city");

        fun condition(): String = "$columnExpr = :$paramName"
    }

    class Builder {
        private val values = EnumMap<Filter, Any>(Filter::class.java)

        fun withRegion(region: String?): Builder {
            if (!region.isNullOrBlank()) values[Filter.REGION] = region
            return this
        }

        fun withCity(city: String?): Builder {
            if (!city.isNullOrBlank()) values[Filter.CITY] = city
            return this
        }

        fun build(): AccountSpecification {
            val whereParts = mutableListOf<String>()
            val bound = LinkedHashMap<String, Any>()

            for ((filter, value) in values) {
                whereParts += filter.condition()
                bound[filter.paramName] = value
            }

            val sql = buildString {
                append(SELECT_PREFIX)
                if (whereParts.isNotEmpty()) {
                    append(" where ").append(whereParts.joinToString(" and "))
                }
                append(SELECT_POSTFIX)
            }

            // Create an unmodifiable snapshot of params
            val readOnlyParams: Map<String, Any> = Collections.unmodifiableMap(bound)

            return AccountSpecification(sql, readOnlyParams)
        }
    }
}



// DSL version
// usage
//  val spec = AccountSpecificationDsl {
//     region("EMEA")
//     city("Berlin")
// }
class AccountSpecificationDsl private constructor(
    val sql: String,
    val params: Map<String, Any>
) {

    companion object {
        private const val SELECT_PREFIX = "select * from account ac"
        private const val SELECT_POSTFIX = " order by ac.id desc limit 10"

        /** Kotlin-idiomatic builder: AccountSpecificationDsl { ... } */
        operator fun invoke(init: Builder.() -> Unit): AccountSpecificationDsl {
            val b = Builder()
            b.init()
            return b.build()
        }
    }

    private enum class Filter(val columnExpr: String, val paramName: String) {
        REGION("ac.region", "region"),
        CITY("ac.city", "city");

        fun condition(): String = "$columnExpr = :$paramName"
    }

    class Builder internal constructor() {
        private val values = EnumMap<Filter, Any>(Filter::class.java)

        /** DSL setters: ignore null/blank to avoid useless conditions */
        fun region(value: String?) = apply {
            if (!value.isNullOrBlank()) {
                values[Filter.REGION] = value
            }
        }

        fun city(value: String?) = apply {
            if (!value.isNullOrBlank()) {
                values[Filter.CITY] = value
            }
        }

        internal fun build(): AccountSpecificationDsl {
            val whereParts = mutableListOf<String>()
            val bound = LinkedHashMap<String, Any>()

            for ((filter, value) in values) {
                whereParts += filter.condition()
                bound[filter.paramName] = value
            }

            val sql = buildString {
                append(SELECT_PREFIX)
                if (whereParts.isNotEmpty()) {
                    append(" where ").append(whereParts.joinToString(" and "))
                }
                append(SELECT_POSTFIX)
            }

            // Immutable snapshot
            return AccountSpecificationDsl(sql = sql, params = bound.toMap())
        }
    }
}