import {openAfp} from '@carstenhammer/afp'

export async function render(file: File) {
  const preview = await openAfp(file)
  try {
    const screen: SVGSVGElement = await preview.page(1)
    const print: string = await preview.printSvg(1)
    return {screen, print}
  } finally {
    preview.close()
  }
}
