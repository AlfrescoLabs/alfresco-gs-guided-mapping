/** Same rules as NameNormaliser.java: case, separators, camel case, QName prefix, simple plurals. */
export function normaliseName(name: string | null | undefined): string {
  if (!name) {
    return '';
  }
  let text = name;
  const colon = text.indexOf(':');
  if (colon >= 0 && colon < text.length - 1 && !text.includes(' ')) {
    text = text.substring(colon + 1);
  }
  text = text.replace(/([a-z0-9])([A-Z])/g, '$1 $2');
  return text
    .split(/[/_\-.\s:]+/)
    .filter((token) => token.length > 0)
    .map((token) => singular(token.toLowerCase()))
    .join(' ');
}

function singular(word: string): string {
  if (word.endsWith('ies') && word.length > 3) {
    return word.substring(0, word.length - 3) + 'y';
  }
  if (word.endsWith('s') && word.length > 3) {
    return word.substring(0, word.length - 1);
  }
  return word;
}
