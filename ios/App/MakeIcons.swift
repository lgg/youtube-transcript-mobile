import AppKit
let folder = CommandLine.arguments[1]
for (name, pixels) in [("AppIcon60x60@2x.png",120),("AppIcon60x60@3x.png",180),("AppIcon76x76@2x.png",152),("AppIcon83.5x83.5@2x.png",167),("ShortcutIcon.png",1024)] {
    let image = NSImage(size:NSSize(width:pixels,height:pixels),flipped:false) { rect in
        let u = CGFloat(pixels)/100
        NSColor(calibratedWhite:0.11,alpha:1).setFill(); rect.fill()
        NSColor.white.setStroke()
        let box = NSBezierPath(roundedRect:NSRect(x:19*u,y:24*u,width:62*u,height:52*u),xRadius:9*u,yRadius:9*u)
        box.lineWidth=4*u; box.stroke()
        NSColor.white.setFill()
        for (x,y,w) in [(30.0,59.0,40.0),(30,49,32),(30,39,23)] {
            NSBezierPath(roundedRect:NSRect(x:x*u,y:y*u,width:w*u,height:4*u),xRadius:2*u,yRadius:2*u).fill()
        }
        return true
    }
    guard let tiff=image.tiffRepresentation,let rep=NSBitmapImageRep(data:tiff),let png=rep.representation(using:.png,properties:[:]) else { fatalError("Icon encoding failed") }
    try png.write(to:URL(fileURLWithPath:folder).appendingPathComponent(name))
}
