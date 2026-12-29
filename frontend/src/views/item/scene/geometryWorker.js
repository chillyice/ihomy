import { buildModel } from './geometry.js'

self.onmessage = ({ data: { home, lite } }) => {
  try {
    const model = buildModel(home, lite)
    self.postMessage({ model }, [model.geo.buffer])
  } catch {
    self.postMessage({ failed: true })
  }
}
