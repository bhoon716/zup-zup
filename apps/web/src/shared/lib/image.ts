export const SUPPORTED_IMAGE_TYPES = ["image/jpeg", "image/png"] as const;

export function isSupportedImageType(file: Pick<File, "type">): boolean {
  return SUPPORTED_IMAGE_TYPES.includes(file.type as (typeof SUPPORTED_IMAGE_TYPES)[number]);
}

export async function compressImage(
  file: File,
  maxWidth: number = 1280,
  quality: number = 0.8,
): Promise<File> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.readAsDataURL(file);
    reader.onload = (event) => {
      const img = new Image();
      img.src = event.target?.result as string;
      img.onload = () => {
        const canvas = document.createElement("canvas");
        const scale = Math.min(1, maxWidth / img.width, 4096 / img.height);
        const width = Math.max(1, Math.floor(img.width * scale));
        const height = Math.max(1, Math.floor(img.height * scale));
        canvas.width = width;
        canvas.height = height;

        const ctx = canvas.getContext("2d");
        if (!ctx) {
          reject(new Error("이미지를 처리할 캔버스를 준비하지 못했습니다."));
          return;
        }

        ctx.drawImage(img, 0, 0, width, height);

        const outputType = file.type === "image/png" ? "image/png" : "image/jpeg";
        const outputExtension = outputType === "image/png" ? "png" : "jpg";

        canvas.toBlob(
          (blob) => {
            if (blob) {
              const compressedFile = new File(
                [blob],
                file.name.replace(/\.[^/.]+$/, "") + `.${outputExtension}`,
                {
                  type: outputType,
                  lastModified: Date.now(),
                },
              );
              resolve(compressedFile);
            } else {
              reject(new Error("캔버스 이미지를 파일로 변환하지 못했습니다."));
            }
          },
          outputType,
          quality,
        );
      };
      img.onerror = (err) => reject(err);
    };
    reader.onerror = (err) => reject(err);
  });
}
