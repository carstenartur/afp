export interface AfpPreview {
  readonly pageCount: number
  /** One-based. Keep the handle open while displaying this SVG. */
  page(number: number): Promise<SVGSVGElement>
  close(): void
}
export function openAfp(file: Blob, options?: {signal?: AbortSignal, variations?: Record<string, number>, palette?: number, mixedFonts?: ReadonlyArray<{singleByte: number, doubleByte: number}>}): Promise<AfpPreview>
