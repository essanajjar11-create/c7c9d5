import React, { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { QrCode } from 'lucide-react';

interface QrCodeDisplayProps {
  uri: string;
  dataUrl?: string;
  size?: number;
}

export const QrCodeDisplay: React.FC<QrCodeDisplayProps> = ({ uri, dataUrl, size = 216 }) => {
  const [svgMarkup, setSvgMarkup] = useState<string>('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (dataUrl) {
      setSvgMarkup('');
      setError(null);
      return;
    }
    if (!uri) return;
    let cancelled = false;
    QRCode.toString(uri, {
      type: 'svg',
      width: size,
      margin: 2,
      errorCorrectionLevel: 'M',
      color: {
        dark: '#0F172A',
        light: '#FFFFFF',
      },
    })
      .then((svg) => {
        if (!cancelled) {
          setSvgMarkup(svg);
          setError(null);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(String(err));
        }
      });
    return () => {
      cancelled = true;
    };
  }, [uri, dataUrl, size]);

  if (dataUrl) {
    return (
      <div className="p-3 bg-white rounded-2xl border border-surface-border shadow-sm inline-flex items-center justify-center">
        <img
          src={dataUrl}
          alt="c7c9d5 Hub Pairing QR Code"
          width={size}
          height={size}
          className="rounded-lg block"
        />
      </div>
    );
  }

  if (error || !svgMarkup) {
    return (
      <div
        style={{ width: size + 24, height: size + 24 }}
        className="rounded-2xl bg-surface-low border border-surface-border flex flex-col items-center justify-center gap-2 text-text-muted"
      >
        <QrCode className="w-8 h-8 opacity-50" />
        <span className="text-xs font-mono">{error ? 'QR unavailable' : 'Generating QR…'}</span>
      </div>
    );
  }

  return (
    <div
      className="p-3 bg-white rounded-2xl border border-surface-border shadow-sm inline-flex items-center justify-center"
      aria-label="c7c9d5 Hub Pairing QR Code"
      dangerouslySetInnerHTML={{ __html: svgMarkup }}
    />
  );
};
