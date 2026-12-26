export interface AfpPreview {
  readonly pageCount: number
  /** One-based. Keep the handle open while displaying this SVG. */
  page(number: number): Promise<SVGSVGElement>
  /** One-based print SVG with portable PNG paints. Rejects live embedded text. */
  printSvg(number: number): Promise<string>
  close(): void
}
export function openAfp(file: Blob, options?: {signal?: AbortSignal, gocaNormalWidthPt?: number, resources?: ReadonlyArray<Blob>, variations?: Record<string, number>, palette?: number, mixedFonts?: ReadonlyArray<{singleByte: number, doubleByte: number}>}): Promise<AfpPreview>
