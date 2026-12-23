package tvlab

import "embed"

//go:embed public
var PublicFS embed.FS

//go:embed logo
var BuiltinLogosFS embed.FS

//go:embed fnos/icon-64.png
var FaviconPNG []byte
