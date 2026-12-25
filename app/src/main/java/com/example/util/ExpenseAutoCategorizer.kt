package com.example.util

import com.example.data.local.entity.ExpenseCategoryEntity
import java.util.Locale

/**
 * 100% Free, Offline Smart Indian UPI / Merchant Expense Auto-Categorizer.
 * Matches popular Indian merchants, UPI descriptors, billers, and keywords
 * against the user's configured ExpenseCategoryEntity list.
 */
object ExpenseAutoCategorizer {

    private data class CategoryRule(
        val targetCategoryId: String,
        val fallbackNameKeywords: List<String>,
        val merchantKeywords: List<String>
    )

    private val rules = listOf(
        CategoryRule(
            targetCategoryId = "groceries",
            fallbackNameKeywords = listOf("grocer", "supermarket", "ration"),
            merchantKeywords = listOf(
                "blinkit", "zepto", "instamart", "bigbasket", "bbdaily", "dmart", "d-mart",
                "reliance fresh", "reliance smart", "jiomart", "more supermarket", "spencer",
                "nature's basket", "country delight", "milkbasket", "suprdaily", "kirana",
                "milk", "vegetable", "sabzi", "fruits", "ration", "supermarket", "grocer",
                "star bazaar", "spar ", "lulu hypermarket"
            )
        ),
        CategoryRule(
            targetCategoryId = "food",
            fallbackNameKeywords = listOf("food", "dining"),
            merchantKeywords = listOf(
                "swiggy", "zomato", "eatclub", "box8", "faasos", "behrouz", "ovenstory",
                "dominos", "domino's", "pizza", "mcdonald", "kfc", "burger king", "subway",
                "starbucks", "third wave", "blue tokai", "chaayos", "chai", "coffee",
                "haldiram", "bikanervala", "barbeque", "biryani", "udupi", "darshini",
                "restaurant", "cafe", "bakery", "dinner", "lunch", "breakfast", "snack",
                "sweets", "dineout", "eazydiner", "magicpin"
            )
        ),
        CategoryRule(
            targetCategoryId = "transport",
            fallbackNameKeywords = listOf("transport", "fuel"),
            merchantKeywords = listOf(
                "uber", "ola ", "olacabs", "rapido", "namma yatri", "blusmart", "meru",
                "metro", "dmrc", "bmrc", "namma metro", "bmtc", "best bus", "chalo",
                "petrol", "diesel", "fuel", "hpcl", "bpcl", "indianoil", "indian oil",
                "iocl", "shell ", "nayara", "jio-bp", "fastag", "nhai", "toll", "parking",
                "auto ", "rickshaw", "cab", "service center", "tyre", "puc"
            )
        ),
        CategoryRule(
            targetCategoryId = "utilities",
            fallbackNameKeywords = listOf("utilit", "bill"),
            merchantKeywords = listOf(
                "bescom", "msedcl", "mahavitaran", "tata power", "adani electricity", "bses",
                "cesc", "tneb", "tangedco", "uppcl", "bwssb", "water bill", "electricity",
                "power bill", "airtel", "jio ", "jiofiber", "act fibernet", "hathway", "vi ",
                "vodafone", "bsnl", "recharge", "broadband", "wifi", "dth", "tata play",
                "dish tv", "mahanagar gas", "indraprastha gas", "igl", "adani gas", "indane",
                "hp gas", "bharatgas", "cylinder", "lpg", "piped gas"
            )
        ),
        CategoryRule(
            targetCategoryId = "rent",
            fallbackNameKeywords = listOf("rent", "housing"),
            merchantKeywords = listOf(
                "house rent", "flat rent", "room rent", "rent", "nobroker", "nestaway",
                "mygate", "adda ", "nobrokerhood", "society maintenance", "maintenance",
                "security deposit", "brokerage", "pg rent", "hostel fee"
            )
        ),
        CategoryRule(
            targetCategoryId = "shopping",
            fallbackNameKeywords = listOf("shop"),
            merchantKeywords = listOf(
                "amazon", "amzn", "flipkart", "myntra", "ajio", "nykaa", "meesho",
                "tatacliq", "tata cliq", "croma", "reliance digital", "vijay sales",
                "decathlon", "zara", "h&m", "uniqlo", "westside", "pantaloons", "zudio",
                "lenskart", "titan", "ikea", "pepperfry", "urban ladder", "shoppers stop",
                "lifestyle", "apparel", "shoes", "electronics"
            )
        ),
        CategoryRule(
            targetCategoryId = "travel",
            fallbackNameKeywords = listOf("travel", "holiday"),
            merchantKeywords = listOf(
                "irctc", "confirmtkt", "ixigo", "makemytrip", "mmt", "goibibo", "easemytrip",
                "cleartrip", "yatra", "indigo", "6e", "air india", "akasa", "spicejet",
                "vistara", "redbus", "abhibus", "oyo", "treebo", "fabhotel", "airbnb",
                "booking.com", "agoda", "taj ", "marriott", "flight", "train", "hotel",
                "holiday", "resort", "visa fee", "forex"
            )
        ),
        CategoryRule(
            targetCategoryId = "medical",
            fallbackNameKeywords = listOf("medic", "health"),
            merchantKeywords = listOf(
                "apollo", "pharmeasy", "1mg", "tata 1mg", "netmeds", "medplus", "truemeds",
                "practo", "cult.fit", "lal path", "thyrocare", "metropolis", "diagnostic",
                "hospital", "clinic", "doctor", "dentist", "dental", "pharmacy", "chemist",
                "medicine", "medical", "lab test", "health check", "optician"
            )
        ),
        CategoryRule(
            targetCategoryId = "insurance",
            fallbackNameKeywords = listOf("insur", "premium"),
            merchantKeywords = listOf(
                "lic ", "hdfc life", "hdfc ergo", "icici prudential", "icici lombard",
                "sbi life", "max life", "bajaj allianz", "tata aia", "niva bupa",
                "star health", "care health", "policybazaar", "acko", "digit insurance",
                "ditto", "term insurance", "health insurance", "car insurance", "bike insurance",
                "motor insurance", "insurance"
            )
        ),
        CategoryRule(
            targetCategoryId = "subscriptions",
            fallbackNameKeywords = listOf("subscrip", "software"),
            merchantKeywords = listOf(
                "netflix", "prime video", "amazon prime", "hotstar", "jiohotstar", "sonyliv",
                "zee5", "spotify", "apple music", "youtube", "yt premium", "icloud",
                "google one", "dropbox", "chatgpt", "openai", "claude", "gemini", "notion",
                "canva", "adobe", "microsoft 365", "github", "vercel", "aws ", "domain",
                "hosting", "subscription", "membership", "cultfit", "gym"
            )
        ),
        CategoryRule(
            targetCategoryId = "entertainment",
            fallbackNameKeywords = listOf("entertain", "leisure"),
            merchantKeywords = listOf(
                "bookmyshow", "bms", "pvr", "inox", "cinepolis", "district by zomato",
                "movie", "cinema", "concert", "standup", "bowling", "arcade", "steam",
                "playstation", "xbox", "nintendo", "pub", "brewery", "club"
            )
        ),
        CategoryRule(
            targetCategoryId = "education",
            fallbackNameKeywords = listOf("educat", "course"),
            merchantKeywords = listOf(
                "udemy", "coursera", "scaler", "upgrad", "unacademy", "byju", "physics wallah",
                "allen", "aakash", "school", "college", "university", "tuition", "coaching",
                "exam fee", "crossword", "bookstore", "books", "kindle"
            )
        ),
        CategoryRule(
            targetCategoryId = "family",
            fallbackNameKeywords = listOf("family", "child"),
            merchantKeywords = listOf(
                "firstcry", "hopscotch", "hamleys", "diaper", "baby", "daycare",
                "parents", "family", "gift", "rakhi", "diwali", "puja", "flower"
            )
        )
    )

    fun suggestCategory(
        title: String,
        availableCategories: List<ExpenseCategoryEntity>
    ): ExpenseCategoryEntity? {
        val clean = title.trim().lowercase(Locale.US)
        if (clean.length < 2 || availableCategories.isEmpty()) return null

        for (rule in rules) {
            if (rule.merchantKeywords.any { kw -> clean.contains(kw.trim()) }) {
                val exactMatch = availableCategories.firstOrNull {
                    it.id.equals(rule.targetCategoryId, ignoreCase = true)
                }
                if (exactMatch != null) return exactMatch

                val nameMatch = availableCategories.firstOrNull { cat ->
                    val nameLower = cat.name.lowercase(Locale.US)
                    rule.fallbackNameKeywords.any { fb -> nameLower.contains(fb) }
                }
                if (nameMatch != null) return nameMatch
            }
        }
        return null
    }

    fun suggestCategoryId(
        title: String,
        availableCategories: List<ExpenseCategoryEntity>
    ): String? = suggestCategory(title, availableCategories)?.id
}
