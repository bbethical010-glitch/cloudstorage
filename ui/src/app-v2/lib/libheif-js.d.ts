declare module 'libheif-js' {
  interface Dots { data: Uint8ClampedArray; width: number; height: number }
  interface HeifPhoto { get_width(): number; get_height(): number; display(into: Dots, done: (shown: Dots | null) => void): void }
  const libheif: { HeifDecoder: new () => { decode(bytes: Uint8Array): HeifPhoto[] } };
  export default libheif;
}
