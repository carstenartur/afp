export interface AfpPreview {
  readonly runtime: 'js'|'wasm'
  readonly pageCount: number
  rasterFile(number:number, width:number, height:number, format?:'png'|'pdf', rows?:number): Promise<Blob>
  /** Strict shared rendering. Consume strips in order and discard partial output on error. */
  rasterBands(number: number, width: number, height: number, rows?: number): AsyncIterable<{top:number, image:ImageData}>
  /** Shared rasterizer with print SVG fallback unless strict is set. */
  raster(number: number, width: number, height: number, options?: {strict?: boolean}): Promise<ImageData>
  /** One-based. Keep the handle open while displaying this SVG. */
  page(number: number): Promise<SVGSVGElement>
  /** Inclusive one-based range. Renders only when the consumer asks for another page. */
  pages(first?: number, last?: number): AsyncIterableIterator<SVGSVGElement>
  /** One-based print SVG with portable PNG paints. Rejects live embedded text. */
  printSvg(number: number): Promise<string>
  /** One-based inclusive pages. Supply a trusted sRGB ICC profile for PDF/A-2b. */
  pdf(options?: {first?: number, last?: number, font?: Uint8Array, srgbProfile?: Uint8Array}): Promise<Blob>
  close(): void
}
export function openAfp(file: Blob, options?: {runtime?: "auto"|"js"|"wasm", signal?: AbortSignal, sharedPhotos?: boolean, wholePointJpegs?: boolean, gocaNormalWidthPt?: number, cmykProfile?: Blob, resources?: ReadonlyArray<Blob>, variations?: Record<string, number>, palette?: number, mixedFonts?: ReadonlyArray<{singleByte: number, doubleByte: number}>}): Promise<AfpPreview>
