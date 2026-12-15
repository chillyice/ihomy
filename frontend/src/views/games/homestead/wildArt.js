import beasts from '@/assets/games/homestead/wild-beasts.webp'
import places from '@/assets/games/homestead/wild-places.webp'

export function wildPortrait(index) {
  return {
    backgroundImage: `url('${beasts}')`,
    backgroundSize: '400% 400%',
    backgroundPosition: `${((index % 4) * 100) / 3}% ${(Math.floor(index / 4) * 100) / 3}%`,
  }
}

export function wildScene(index) {
  return {
    backgroundImage: `url('${places}')`,
    backgroundSize: '100% 400%',
    backgroundPosition: `center ${(index * 100) / 3}%`,
  }
}
