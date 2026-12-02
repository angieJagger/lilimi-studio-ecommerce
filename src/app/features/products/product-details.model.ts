export interface ProductDetailEntry {
  readonly key: string;
  readonly pl: string;
  readonly en: string;
}

export interface ProductDetails {
  readonly entries: readonly ProductDetailEntry[];
}

export const DIGITAL_DETAIL_FIELDS = [
  { key: 'fileFormats', pl: 'Formaty plików po zakupie', en: 'Included file formats' },
  { key: 'fileSizes', pl: 'Wielkości plików i paczki ZIP', en: 'File and ZIP sizes' },
  { key: 'designDimensions', pl: 'Wymiary haftu i wymagany tamborek', en: 'Design dimensions and required hoop' },
  { key: 'compatibility', pl: 'Zgodność ze sprzętem i oprogramowaniem', en: 'Hardware and software compatibility' },
  { key: 'license', pl: 'Licencja i zasady wykorzystania', en: 'Licence and permitted use' },
] as const;

export const PHYSICAL_DETAIL_FIELDS = [
  { key: 'composition', pl: 'Skład materiałowy', en: 'Material composition' },
  { key: 'care', pl: 'Pielęgnacja i użytkowanie', en: 'Care and use' },
  { key: 'measurements', pl: 'Wymiary / tabela rozmiarów', en: 'Measurements / size guide' },
  { key: 'manufacturer', pl: 'Producent — nazwa, adres pocztowy i elektroniczny', en: 'Manufacturer — name, postal and electronic address' },
  { key: 'responsiblePerson', pl: 'Osoba odpowiedzialna w UE — jeżeli wymagana', en: 'EU responsible person — where required' },
  { key: 'productIdentifier', pl: 'Identyfikacja produktu — model / kod', en: 'Product identification — model / code' },
  { key: 'safety', pl: 'Ostrzeżenia i informacje o bezpieczeństwie', en: 'Warnings and safety information' },
] as const;

export function productDetailFields(digital: boolean) {
  return digital ? DIGITAL_DETAIL_FIELDS : PHYSICAL_DETAIL_FIELDS;
}
