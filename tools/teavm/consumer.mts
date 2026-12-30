import {openAfp, openPpml} from '@carstenhammer/afp'

export async function render(file: File) {
  const preview = await openAfp(file)
  try {
    const screen: SVGSVGElement = await preview.page(1)
    const print: string = await preview.printSvg(1)
    const text: string = await preview.text(1)
    const pdf: Blob = await preview.pdf({last:1, bookmarks:[{page:1, title:'First page'}]})
    return {screen, print, text, pdf}
  } finally {
    preview.close()
  }
}

export async function renderPpml(file: File, resources: ReadonlyMap<string, Blob>) {
  const preview = await openPpml(file, {resources})
  try {
    const number = preview.documents[0].first
    const info = preview.pageInfo(number)
    const page: SVGSVGElement = await preview.page(number)
    return {page, info, close:preview.close}
  } catch (error) {
    preview.close()
    throw error
  }
}
