import { BRAND } from '../brand.js';

/** Logo mit Firmen- und Produktname. `inverted` für dunkle Hintergründe. */
export default function BrandMark({ size = 36, inverted = false, large = false }) {
  return (
    <div className={`brandmark${inverted ? ' inverted' : ''}${large ? ' large' : ''}`}>
      <img src={BRAND.logoSrc} width={size} height={size} alt="" className="brandmark-logo" />
      <div className="brandmark-text">
        <span className="brandmark-company">{BRAND.company}</span>
        <span className="brandmark-product">{BRAND.product}</span>
      </div>
    </div>
  );
}
