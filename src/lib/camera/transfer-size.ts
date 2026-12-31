export const TRANSFER_SIZE_KEY = "alpha-remote-transfer-size";

export type TransferSize = "original" | "2m" | "vga";

export const TRANSFER_SIZES: { value: TransferSize; label: string }[] = [
  { value: "original", label: "Original" },
  { value: "2m", label: "2M" },
  { value: "vga", label: "VGA" },
];

export function parseTransferSize(value: string | null | undefined): TransferSize {
  if (value === "2m" || value === "vga" || value === "original") return value;
  return "original";
}
