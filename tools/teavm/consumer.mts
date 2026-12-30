import {openAfp} from '@carstenhammer/afp'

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
