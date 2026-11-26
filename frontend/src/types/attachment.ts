export type Attachment = {
  size: number;
  fileName: string;
  mimeType: string;
  path: string;
  url: string;
  blob: Blob;
};

export function isImageAttachment(attachment: Pick<Attachment, 'mimeType'>): boolean {
  return attachment.mimeType?.toLowerCase().startsWith('image/') ?? false;
}
