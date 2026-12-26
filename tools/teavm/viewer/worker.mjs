import {render} from './preview.mjs'
import cp500 from './cp500.mjs'

self.onmessage = ({data}) => {
  try {
    let length = 0
    const pages = render(new Uint8Array(data), cp500, 10, 6, svg => {
      length += svg.length
      if (length > 16000000) throw new Error('Preview output limit exceeded')
      self.postMessage({svg})
    })
    self.postMessage({pages})
  } catch (error) {
    self.postMessage({error: error.message || 'Invalid AFP document'})
  }
}
