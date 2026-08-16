import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable

@Serializable
data class TocNode(
    val title: String,
    val pageIndex: Int,
    val children: List<TocNode>? = null
)

val jsonStr = """
[
  {
    "title": "A",
    "pageIndex": 1,
    "children": [
      {
        "title": "a",
        "pageIndex": 2,
        "children": [
          {
            "title": "c",
            "pageIndex": 3
          }
        ]
      }
    ]
  }
]
"""

val json = Json { ignoreUnknownKeys = true }
val nodes = json.decodeFromString<List<TocNode>>(jsonStr)

fun flatten(nodes: List<TocNode>, prefix: String = ""): List<String> {
    val result = mutableListOf<String>()
    for (node in nodes) {
        val currentTitle = if (prefix.isEmpty()) node.title else "${prefix} > ${node.title}"
        result.add("$currentTitle (Page ${node.pageIndex})")
        if (!node.children.isNullOrEmpty()) {
            result.addAll(flatten(node.children, currentTitle))
        }
    }
    return result
}

println(flatten(nodes).joinToString("\n"))
