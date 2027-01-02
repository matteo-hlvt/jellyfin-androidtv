import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Crackflix: draws the launcher banner and the square icon of old Android versions.
 *
 * The build draws them because the line under the wordmark belongs to one installation and may not be in the repository. The moon has
 * the proportions of `MoonLogo` in `:crackflix:ui`. The icon of Android 8 and later is `mipmap-anydpi-v26/app_icon.xml`.
 */
@CacheableTask
abstract class LauncherArtworkTask : DefaultTask() {
	/** Line under the wordmark, or blank for none. */
	@get:Input
	abstract val byline: Property<String>

	@get:InputFile
	@get:PathSensitive(PathSensitivity.NONE)
	abstract val wordmark: RegularFileProperty

	@get:InputFile
	@get:PathSensitive(PathSensitivity.NONE)
	abstract val bylineFont: RegularFileProperty

	/** For the last word of the line, which is a name. */
	@get:InputFile
	@get:PathSensitive(PathSensitivity.NONE)
	abstract val nameFont: RegularFileProperty

	@get:OutputDirectory
	abstract val outputDirectory: DirectoryProperty

	@TaskAction
	fun draw() {
		System.setProperty("java.awt.headless", "true")

		val wordmark = ImageIO.read(wordmark.get().asFile).trimmed()
		val (plain, bold) = listOf(bylineFont, nameFont).map { Font.createFont(Font.TRUETYPE_FONT, it.get().asFile) }
		val text = byline.get().trim()

		val output = outputDirectory.get().asFile
		output.deleteRecursively()
		for ((density, scale) in Densities) {
			val folder = output.resolve("mipmap-$density").apply { mkdirs() }
			save(folder.resolve("app_banner.png"), BannerWidth, BannerHeight, scale) { banner(wordmark, plain, bold, text) }
			save(folder.resolve("app_icon.png"), IconSize, IconSize, scale) { icon() }
		}
	}

	private fun Graphics2D.banner(wordmark: BufferedImage, plain: Font, bold: Font, byline: String) {
		background(BannerWidth, BannerHeight)

		val wordmarkHeight = WordmarkWidth * wordmark.height / wordmark.width
		val textHeight = if (byline.isEmpty()) 0.0 else BylineGap + BylineSize * LetterHeight
		val moonWidth = MoonSize * MoonExtent
		val left = (BannerWidth - moonWidth - MoonGap - WordmarkWidth) / 2
		val textLeft = left + moonWidth + MoonGap
		val top = (BannerHeight - wordmarkHeight - textHeight) / 2

		// The gradient disc and the notch above it are centred on the text as one shape.
		moon(left, BannerHeight / 2 - MoonSize * MoonExtentAbove / 2 + MoonSize * (MoonExtentAbove - 1), MoonSize)
		drawImage(
			wordmark,
			AffineTransform(WordmarkWidth / wordmark.width, 0.0, 0.0, wordmarkHeight / wordmark.height, textLeft, top),
			null,
		)
		if (byline.isNotEmpty()) byline(plain, bold, byline, textLeft + 1, top + wordmarkHeight + textHeight)
	}

	/** The same as `Byline` of the sign-in page: the last word is a name, whose ending has the colour of the cursor behind it. */
	private fun Graphics2D.byline(plain: Font, bold: Font, text: String, left: Double, baseline: Double) {
		val name = text.lastIndexOf(' ') + 1
		val ending = text.lastIndexOf('.').takeIf { it > name } ?: text.length
		// A long line gets smaller letters, it never becomes wider than the wordmark.
		val size = minOf(BylineSize, (WordmarkWidth - 2) / (text.length * LetterWidth + CursorGap + CursorWidth))

		fun letter(index: Int): Shape = (if (index < name) plain else bold)
			.deriveFont(size.toFloat())
			.createGlyphVector(fontRenderContext, text[index].toString())
			.getOutline((index * size * LetterWidth).toFloat(), 0f)

		val place = AffineTransform.getTranslateInstance(left - letter(0).bounds2D.x, baseline)
		for (index in text.indices) {
			color = if (index < name) Ink.withAlpha(.62) else if (index < ending) Ink else Accent
			fill(place.createTransformedShape(letter(index)))
		}
		color = Accent
		val cursor = Rectangle2D.Double(
			size * (text.length * LetterWidth + CursorGap), -size * CursorHeight, size * CursorWidth, size * CursorHeight,
		)
		fill(place.createTransformedShape(cursor))
	}

	private fun Graphics2D.icon() {
		background(IconSize, IconSize)
		val size = IconSize * .6
		moon(
			(IconSize - size * MoonExtent) / 2,
			(IconSize - size * MoonExtentAbove) / 2 + size * (MoonExtentAbove - 1),
			size,
		)
	}

	/** The logo's gradient disc of [size] at [x], [y] with its glow and the dark disc that partly covers it. */
	private fun Graphics2D.moon(x: Double, y: Double, size: Double) {
		val radius = size / 2
		glow(x + radius, y + radius, radius * 1.02, blur = size * .30, alpha = .34)
		glow(x + radius, y + radius + size * .05, radius, blur = size * .11, alpha = .42)
		paint = LinearGradientPaint(
			x.toFloat(), y.toFloat(), (x + size).toFloat(), (y + size).toFloat(),
			floatArrayOf(0f, .52f, 1f),
			arrayOf(Cyan, Violet, Pink),
		)
		fill(Ellipse2D.Double(x, y, size, size))
		color = Notch
		fill(Ellipse2D.Double(x + size * 16 / 48, y - size * 6 / 48, size * 42 / 48, size * 42 / 48))
	}

	/** A disc of cyan light with an edge blurred by a standard deviation of [blur]. */
	private fun Graphics2D.glow(x: Double, y: Double, radius: Double, blur: Double, alpha: Double) {
		val reach = radius + blur * 3
		val stops = 48
		paint = RadialGradientPaint(
			x.toFloat(), y.toFloat(), reach.toFloat(),
			FloatArray(stops + 1) { it / stops.toFloat() },
			Array(stops + 1) {
				val distance = (reach * it / stops - radius) / blur
				// Close to the normal distribution, and exactly nothing at the edge.
				val strength = 1 / (1 + exp(1.7 * distance)) - 1 / (1 + exp(1.7 * 3))
				Cyan.withAlpha(alpha * strength.coerceAtLeast(0.0))
			},
		)
		fill(Ellipse2D.Double(x - reach, y - reach, reach * 2, reach * 2))
	}

	private fun Graphics2D.background(width: Double, height: Double) {
		val area = Rectangle2D.Double(0.0, 0.0, width, height)
		color = Ground
		fill(area)
		for ((x, y, light) in listOf(Triple(.08, .0, Cyan.withAlpha(.24)), Triple(1.0, 1.0, Violet.withAlpha(.22)))) {
			paint = RadialGradientPaint(
				(width * x).toFloat(), (height * y).toFloat(), (width * .8).toFloat(),
				floatArrayOf(0f, 1f),
				arrayOf(light, light.withAlpha(.0)),
			)
			fill(area)
		}
	}

	/** Draws in units of 1/160 inch, large first, so that small letters keep even edges. */
	private fun save(file: File, width: Double, height: Double, scale: Double, draw: Graphics2D.() -> Unit) {
		val pixelWidth = (width * scale).roundToInt()
		val pixelHeight = (height * scale).roundToInt()
		val large = BufferedImage(pixelWidth * Oversampling, pixelHeight * Oversampling, BufferedImage.TYPE_INT_RGB)
		large.createGraphics().apply {
			setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
			setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
			setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
			setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
			scale(scale * Oversampling, scale * Oversampling)
			draw()
			dispose()
		}

		val image = BufferedImage(pixelWidth, pixelHeight, BufferedImage.TYPE_INT_RGB)
		val block = IntArray(Oversampling * Oversampling * 3)
		for (y in 0 until pixelHeight) for (x in 0 until pixelWidth) {
			large.raster.getPixels(x * Oversampling, y * Oversampling, Oversampling, Oversampling, block)
			val sums = IntArray(3)
			block.forEachIndexed { index, value -> sums[index % 3] += value }
			val samples = Oversampling * Oversampling
			image.raster.setPixel(x, y, IntArray(3) { (sums[it] + samples / 2) / samples })
		}
		ImageIO.write(image, "png", file)
	}

	/** Without the transparent edges. */
	private fun BufferedImage.trimmed(): BufferedImage {
		fun opaque(x: Int, y: Int) = getRGB(x, y) ushr 24 > 127
		val columns = (0 until width).filter { x -> (0 until height).any { y -> opaque(x, y) } }
		val rows = (0 until height).filter { y -> (0 until width).any { x -> opaque(x, y) } }
		return getSubimage(columns.first(), rows.first(), columns.last() - columns.first() + 1, rows.last() - rows.first() + 1)
	}

	private fun Color.withAlpha(alpha: Double) = Color(red, green, blue, (alpha * 255).roundToInt())

	private companion object {
		val Densities = mapOf("mdpi" to .5, "hdpi" to .75, "xhdpi" to 1.0, "xxhdpi" to 1.5, "xxxhdpi" to 2.0)
		const val Oversampling = 6

		// Pixels at xhdpi, the density of a TV.
		const val BannerWidth = 320.0
		const val BannerHeight = 180.0
		const val IconSize = 160.0
		const val MoonSize = 61.0
		const val MoonGap = 13.0
		const val WordmarkWidth = 190.0
		const val BylineGap = 9.0
		const val BylineSize = 18.0

		/** The width and height of the logo with the part of the notch outside the gradient disc. */
		const val MoonExtent = 58 / 48.0
		const val MoonExtentAbove = 54 / 48.0

		// The line under the wordmark, as parts of its size.
		const val LetterHeight = .73
		const val LetterWidth = .6 - .035
		const val CursorGap = .2
		const val CursorWidth = .24
		const val CursorHeight = .72

		val Cyan = Color(0x5C, 0xC8, 0xF2)
		val Violet = Color(0x8E, 0x7B, 0xF0)
		val Pink = Color(0xE8, 0x6B, 0xC8)
		val Ground = Color(0x0D, 0x13, 0x20)
		val Notch = Color(0x0B, 0x0F, 0x19)
		val Ink = Color(0xF4, 0xF2, 0xED)
		val Accent = Color(0x6E, 0x56, 0xF8)
	}
}
