import { PDFDocument, StandardFonts, rgb } from 'pdf-lib';
import QRCode from 'qrcode';
import { siteConfig } from '@/config/site';

export interface CertificatePdfInput {
  code: string;
  recipientName: string;
  treeCount: number;
  speciesCount: number;
  issuedAt: string;
  organizationName?: string | null;
}

export async function generateCertificatePdfBytes(input: CertificatePdfInput): Promise<Uint8Array> {
  const doc = await PDFDocument.create();
  const page = doc.addPage([842, 595]); // A4 landscape
  const { width, height } = page.getSize();

  const serifBold = await doc.embedFont(StandardFonts.TimesRomanBold);
  const sans = await doc.embedFont(StandardFonts.Helvetica);
  const sansBold = await doc.embedFont(StandardFonts.HelveticaBold);

  // Warm paper background & canopy border
  page.drawRectangle({ x: 0, y: 0, width, height, color: rgb(0.98, 0.976, 0.965) });
  page.drawRectangle({
    x: 28,
    y: 28,
    width: width - 56,
    height: height - 56,
    borderColor: rgb(0.086, 0.188, 0.125),
    borderWidth: 2
  });
  page.drawRectangle({
    x: 38,
    y: 38,
    width: width - 76,
    height: height - 76,
    borderColor: rgb(0.18, 0.435, 0.251),
    borderWidth: 0.75
  });

  // Brand header
  page.drawText(siteConfig.brandName.toUpperCase(), {
    x: 68,
    y: height - 92,
    size: 13,
    font: sansBold,
    color: rgb(0.18, 0.435, 0.251)
  });

  page.drawText('Certificate of Tree Planting Record', {
    x: 68,
    y: height - 150,
    size: 34,
    font: serifBold,
    color: rgb(0.086, 0.188, 0.125)
  });

  page.drawText('This document records planting entries logged and verified in Treequill:', {
    x: 68,
    y: height - 198,
    size: 13,
    font: sans,
    color: rgb(0.294, 0.345, 0.31)
  });

  page.drawText(input.recipientName, {
    x: 68,
    y: height - 248,
    size: 28,
    font: serifBold,
    color: rgb(0.102, 0.129, 0.11)
  });

  if (input.organizationName) {
    page.drawText(`Organization: ${input.organizationName}`, {
      x: 68,
      y: height - 278,
      size: 13,
      font: sansBold,
      color: rgb(0.612, 0.353, 0.235)
    });
  }

  const summaryLine = `${input.treeCount.toLocaleString()} tree(s) recorded across ${input.speciesCount} distinct species`;
  page.drawText(summaryLine, {
    x: 68,
    y: height - 328,
    size: 17,
    font: sansBold,
    color: rgb(0.086, 0.188, 0.125)
  });

  const issuedDate = new Date(input.issuedAt).toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'long',
    day: 'numeric'
  });

  page.drawText(`Issued: ${issuedDate}`, {
    x: 68,
    y: 128,
    size: 11,
    font: sans,
    color: rgb(0.294, 0.345, 0.31)
  });
  page.drawText(`Verification Code: ${input.code}`, {
    x: 68,
    y: 108,
    size: 11,
    font: sansBold,
    color: rgb(0.086, 0.188, 0.125)
  });

  const verifyUrl = `${siteConfig.siteUrl}/verify/${encodeURIComponent(input.code)}`;
  page.drawText(`Verify online: ${verifyUrl}`, {
    x: 68,
    y: 88,
    size: 10,
    font: sans,
    color: rgb(0.18, 0.435, 0.251)
  });

  page.drawText(
    'Note: Record of self-reported/photo-tracked planting entries. Not a certified carbon offset credit.',
    {
      x: 68,
      y: 58,
      size: 8.5,
      font: sans,
      color: rgb(0.45, 0.48, 0.46)
    }
  );

  // Embed verification QR code
  const qrDataUrl = await QRCode.toDataURL(verifyUrl, {
    margin: 1,
    width: 180,
    color: { dark: '#163020', light: '#FAF9F6' }
  });
  const qrPngBytes = Uint8Array.from(atob(qrDataUrl.split(',')[1] || ''), (c) => c.charCodeAt(0));
  const qrImage = await doc.embedPng(qrPngBytes);
  page.drawImage(qrImage, {
    x: width - 196,
    y: 78,
    width: 120,
    height: 120
  });

  return doc.save();
}

export interface OrgReportPdfInput {
  orgName: string;
  brandColorHex: string;
  totalTrees: number;
  totalRecords: number;
  uniqueSpecies: number;
  memberCount: number;
  topSpecies: Array<{ name: string; trees: number }>;
  challenges: Array<{ title: string; targetTrees: number; endsAt: string }>;
  estCo2LowKg: number;
  estCo2HighKg: number;
}

function hexToRgbTuple(hex: string): [number, number, number] {
  const clean = hex.replace('#', '');
  if (!/^[0-9a-fA-F]{6}$/.test(clean)) return [0.086, 0.188, 0.125];
  return [
    parseInt(clean.slice(0, 2), 16) / 255,
    parseInt(clean.slice(2, 4), 16) / 255,
    parseInt(clean.slice(4, 6), 16) / 255
  ];
}

export async function generateOrgReportPdfBytes(input: OrgReportPdfInput): Promise<Uint8Array> {
  const doc = await PDFDocument.create();
  const page = doc.addPage([595, 842]); // A4 portrait
  const { width, height } = page.getSize();
  const serifBold = await doc.embedFont(StandardFonts.TimesRomanBold);
  const sans = await doc.embedFont(StandardFonts.Helvetica);
  const sansBold = await doc.embedFont(StandardFonts.HelveticaBold);

  const [r, g, b] = hexToRgbTuple(input.brandColorHex);

  page.drawRectangle({ x: 0, y: height - 110, width, height: 110, color: rgb(r, g, b) });
  page.drawText(`${siteConfig.brandName} Organization Impact Report`, {
    x: 48,
    y: height - 46,
    size: 11,
    font: sansBold,
    color: rgb(0.86, 0.94, 0.88)
  });
  page.drawText(input.orgName, {
    x: 48,
    y: height - 82,
    size: 24,
    font: serifBold,
    color: rgb(1, 1, 1)
  });

  let y = height - 150;
  page.drawText(`Generated on ${new Date().toLocaleDateString('en-US')}`, {
    x: 48,
    y,
    size: 10,
    font: sans,
    color: rgb(0.35, 0.38, 0.36)
  });

  y -= 36;
  const kpis = [
    `Total Trees Recorded: ${input.totalTrees.toLocaleString()}`,
    `Planting Events: ${input.totalRecords.toLocaleString()}`,
    `Distinct Species: ${input.uniqueSpecies}`,
    `Active Team Members: ${input.memberCount}`,
    `Estimated Annual CO2 Range*: ${input.estCo2LowKg} - ${input.estCo2HighKg} kg/year`
  ];
  for (const line of kpis) {
    page.drawText(line, { x: 48, y, size: 12, font: sansBold, color: rgb(0.1, 0.13, 0.11) });
    y -= 22;
  }

  y -= 18;
  page.drawText('Top Planted Species', { x: 48, y, size: 14, font: serifBold, color: rgb(r, g, b) });
  y -= 20;
  for (const sp of input.topSpecies.slice(0, 8)) {
    page.drawText(`- ${sp.name}: ${sp.trees.toLocaleString()} trees`, {
      x: 56,
      y,
      size: 11,
      font: sans,
      color: rgb(0.2, 0.24, 0.21)
    });
    y -= 18;
  }

  if (input.challenges.length > 0 && y > 160) {
    y -= 18;
    page.drawText('Team Challenges', { x: 48, y, size: 14, font: serifBold, color: rgb(r, g, b) });
    y -= 20;
    for (const ch of input.challenges.slice(0, 5)) {
      page.drawText(
        `- ${ch.title} (Goal: ${ch.targetTrees.toLocaleString()} trees by ${new Date(ch.endsAt).toLocaleDateString('en-US')})`,
        { x: 56, y, size: 11, font: sans, color: rgb(0.2, 0.24, 0.21) }
      );
      y -= 18;
    }
  }

  page.drawText(
    `*CO2 values are species-stage estimate ranges per ${siteConfig.siteUrl}/methodology and are not certified carbon offsets.`,
    { x: 48, y: 46, size: 8.5, font: sans, color: rgb(0.45, 0.48, 0.46) }
  );

  return doc.save();
}

export function downloadPdfBytes(filename: string, bytes: Uint8Array): void {
  const safeBuffer = new Uint8Array(bytes).buffer;
  const blob = new Blob([safeBuffer], { type: 'application/pdf' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}
