// Photo fixtures for the iOS photo flows (kmp/maestro/ios/README.md, "Photo flows").
// Run: swift kmp/maestro/ios/fixtures/make-fixtures.swift kmp/maestro/ios/fixtures
//   f-heic.heic    HEIC 1200×900, orientation 1, EXIF date + GPS (Moscow)                    = F-HEIC
//   f-jpeg-p.jpg   JPEG stored 1200×900, EXIF orientation 6 (shown 900×1200), EXIF date + GPS = F-JPEG-P
// Each image has a white block in the stored top-left quadrant, so a screenshot shows the rotation.
import Foundation
import CoreGraphics
import ImageIO

let outDir = CommandLine.arguments[1]

func makeImage(width: Int, height: Int, color: (CGFloat, CGFloat, CGFloat)) -> CGImage {
    let ctx = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
                        space: CGColorSpaceCreateDeviceRGB(),
                        bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
    ctx.setFillColor(red: color.0, green: color.1, blue: color.2, alpha: 1)
    ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
    ctx.setFillColor(red: 1, green: 1, blue: 1, alpha: 1)
    // CGContext origin is bottom-left: this is the top-left quadrant of the stored image.
    ctx.fill(CGRect(x: 0, y: height / 2, width: width / 2, height: height / 2))
    return ctx.makeImage()!
}

func write(_ img: CGImage, to name: String, type: CFString, orientation: Int) {
    let url = URL(fileURLWithPath: outDir + "/" + name)
    let dest = CGImageDestinationCreateWithURL(url as CFURL, type, 1, nil)!
    let gps: [CFString: Any] = [
        kCGImagePropertyGPSLatitude: 55.7558, kCGImagePropertyGPSLatitudeRef: "N",
        kCGImagePropertyGPSLongitude: 37.6173, kCGImagePropertyGPSLongitudeRef: "E",
    ]
    let exif: [CFString: Any] = [kCGImagePropertyExifDateTimeOriginal: "2026:11:15 10:00:00"]
    let props: [CFString: Any] = [
        kCGImageDestinationLossyCompressionQuality: 0.9,
        kCGImagePropertyOrientation: orientation,
        kCGImagePropertyGPSDictionary: gps,
        kCGImagePropertyExifDictionary: exif,
    ]
    CGImageDestinationAddImage(dest, img, props as CFDictionary)
    guard CGImageDestinationFinalize(dest) else { fatalError("could not write \(name)") }
    print("wrote \(url.path)")
}

write(makeImage(width: 1200, height: 900, color: (0.2, 0.6, 0.3)), to: "f-heic.heic", type: "public.heic" as CFString, orientation: 1)
write(makeImage(width: 1200, height: 900, color: (0.8, 0.4, 0.1)), to: "f-jpeg-p.jpg", type: "public.jpeg" as CFString, orientation: 6)
