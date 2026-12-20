import { BRAND } from '../brand.js';

/**
 * Firmenlogo mit dem Produktnamen darunter.
 * `inverted` = helle Logo-Variante für dunkle Hintergründe, `height` = Höhe des Logos in Pixeln.
 */
export default function BrandMark({ height = 40, inverted = false, large = false, showProduct = true }) {
  return (
    <div className={`brandmark${inverted ? ' inverted' : ''}${large ? ' large' : ''}`}>
      <img
        src={inverted ? BRAND.logoLightSrc : BRAND.logoSrc}
        height={height}
        alt={BRAND.company}
        className="brandmark-logo"
        style={{ height, width: 'auto' }}
      />
      {showProduct && <span className="brandmark-product">{BRAND.product}</span>}
    </div>
  );
}
