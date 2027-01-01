package dev.ktools.galeria

/** Dibujos de 9 × 9 puntos, los mismos de Alkoba Archivos: `#` un punto, `o` el punto de acento. */
private val DIBUJOS = mapOf(
    "lapiz" to "......##.|.....#.##|....#.##.|...#.##..|..#.##...|.#.##....|.###.....|o........|.........",
    "lista" to "#.#######|.........|.........|#.#######|.........|.........|o.#######|.........|.........",
    "campo" to "....#....|.#.....#.|...#.#...|.#..o..#.|...#.#...|.#.....#.|....#....|.........|.........",
    "atras" to ".........|...#.....|..#......|.#.......|#########|.#.......|..#......|...#.....|.........",
    "equis" to ".........|.#.....#.|..#...#..|...#.#...|....#....|...#.#...|..#...#..|.#.....#.|.........",
    "mas" to ".........|.........|....#....|.........|....o....|.........|....#....|.........|.........",
    "estrella" to "....#....|....#....|...###...|#########|.###o###.|..#####..|..##.##..|.##...##.|.#.....#.",
    "bolsillo" to "#.......#|#.......#|#...o...#|#.......#|#########|#.......#|#.......#|.#.....#.|..#####..",
    "papelera" to "...###...|#########|.........|.#######.|.#.#.#.#.|.#.#.#.#.|.#.#.#.#.|.#######.|.........",
    "compartir" to "....o....|...###...|..#.#.#..|....#....|....#....|.#..#..#.|.#.....#.|.#######.|.........",
    "carpeta" to ".........|####.....|#########|#########|#########|#########|#######o#|#########|.........",
    "video" to ".........|..#......|..###....|..#####..|..######o|..#####..|..###....|..#......|.........",
)

/** [xy]: x e y de cada punto desde el centro. */
class Trazo(val xy: FloatArray, val acento: BooleanArray)

private val TRAZOS = HashMap<String, Trazo>()

fun trazo(cual: String): Trazo = TRAZOS.getOrPut(cual) {
    val puntos = DIBUJOS.getValue(cual).split('|').flatMapIndexed { y, f -> f.mapIndexedNotNull { x, q -> if (q == '.') null else Triple(x - 4f, y - 4f, q == 'o') } }
    Trazo(FloatArray(puntos.size * 2) { if (it % 2 == 0) puntos[it / 2].first else puntos[it / 2].second }, BooleanArray(puntos.size) { puntos[it].third })
}
