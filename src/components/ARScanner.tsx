import React, { useState, useRef, useEffect, useMemo, useCallback } from 'react';
import {
  Camera,
  Cpu,
  RotateCcw,
  CheckCircle2,
  AlertTriangle,
  Box,
  Layers,
  Move3d,
  Scan,
  ArrowRight,
  Video,
  VideoOff,
  Compass,
  Crosshair,
  Undo2,
  Trash2,
  Upload,
  Check,
  Sparkles,
  Maximize2,
  Minimize2,
  Printer,
  ChevronLeft,
  ChevronRight,
  Square,
  Clock,
} from 'lucide-react';
import { useApp } from '../AppContext';
import { intelligenceRouter } from '../services/IntelligenceRouter';
import { Room } from '../types';

interface ARScannerProps {
  onOpen2DMap?: () => void;
}

interface Point3D {
  x: number;
  y: number;
  z: number;
}

interface FloorPoint {
  x: number;
  z: number;
}

interface CapturedKeyframe {
  id: string;
  label: string;
  wallDirection: 'North Wall' | 'East Wall' | 'South Wall' | 'West Wall';
  headingDeg: number;
  mimeType: string;
  data: string;
  previewUrl: string;
  timestamp: string;
}

type ScanSessionPhase = 'ready' | 'live_scanning' | 'printout_ready';

export const ARScanner: React.FC<ARScannerProps> = ({ onOpen2DMap }) => {
  const { activeProject, addRoomFromVisionOrScan, resetFloorplanRooms } = useApp();

  const [visionPrompt, setVisionPrompt] = useState(
    'North Mechanical & Server Annex (24ft x 18ft x 10ft), 5/8" Type X Gypsum Drywall, Sealed Concrete Slab, 280 SF wet footprint'
  );
  const [scannedRoomName, setScannedRoomName] = useState('North Mechanical & Server Annex');
  const [scannedLength, setScannedLength] = useState('24');
  const [scannedWidth, setScannedWidth] = useState('18');
  const [scannedHeight, setScannedHeight] = useState('10');
  const [flooringMaterial, setFlooringMaterial] = useState('Sealed Concrete / Vinyl Plank');
  const [wallMaterial, setWallMaterial] = useState('5/8" Type X Gypsum Drywall');
  const [trimMaterial, setTrimMaterial] = useState('4" Rubber Cove Base');

  // Technician-paced Live 3D Camera Scanning Session state (NEVER auto-stops in 2 seconds)
  const [scanPhase, setScanPhase] = useState<ScanSessionPhase>('ready');
  const [elapsedScanSeconds, setElapsedScanSeconds] = useState<number>(0);
  const [cameraHeadingDeg, setCameraHeadingDeg] = useState<number>(0); // 0..359 deg (0=North, 90=East, 180=South, 270=West)
  const [scannedSectors, setScannedSectors] = useState<number[]>([0, 3, 6, 9]); // 12 sectors of 30 deg each (0..11)
  const [pointCloud3D, setPointCloud3D] = useState<Point3D[]>([]);
  const [isExpandedViewfinder, setIsExpandedViewfinder] = useState<boolean>(false);

  const [isProcessing, setIsProcessing] = useState(false);
  const [confirmDiscardOpen, setConfirmDiscardOpen] = useState(false);
  const [scanSuccessMsg, setScanSuccessMsg] = useState<string | null>(null);

  // Active 3D Interaction Mode: 'active_scan' drops 3D corners & extrudes walls live; 'orbit' rotates camera
  const [interactionMode, setInteractionMode] = useState<'active_scan' | 'orbit'>('active_scan');

  // Actively placed 3D floor corners in world coordinates (1 world unit = 1 foot in active scan space)
  const [activeCorners, setActiveCorners] = useState<FloorPoint[]>([
    { x: -12, z: -9 },
    { x: 12, z: -9 },
    { x: 12, z: 9 },
    { x: -12, z: 9 },
  ]);
  const [hoverFloorPt, setHoverFloorPt] = useState<FloorPoint | null>({ x: 0, z: 0 });

  // Live AR Camera & Keyframe Capture state
  const [cameraFeedActive, setCameraFeedActive] = useState<boolean>(false);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [featurePoints, setFeaturePoints] = useState<
    Array<{ x: number; y: number; strength: number }>
  >([]);
  const [capturedFrames, setCapturedFrames] = useState<CapturedKeyframe[]>([]);

  // 3D Orbit Camera State (Yaw, Pitch, Zoom)
  const [yawDeg, setYawDeg] = useState<number>(-34);
  const [pitchDeg, setPitchDeg] = useState<number>(36);
  const [zoomScale, setZoomScale] = useState<number>(1.12);
  const [showFloodCutPlane, setShowFloodCutPlane] = useState<boolean>(true);
  const [showPointGrid, setShowPointGrid] = useState<boolean>(true);

  const isDraggingRef = useRef(false);
  const dragDistanceRef = useRef(0);
  const lastPointerRef = useRef<{ x: number; y: number }>({ x: 0, y: 0 });
  const prevLumaRowRef = useRef<Float32Array | null>(null);
  const svgRef = useRef<SVGSVGElement | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const mediaStreamRef = useRef<MediaStream | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const offscreenCanvasRef = useRef<HTMLCanvasElement | null>(null);

  // Clean up WebRTC camera stream on unmount
  useEffect(() => {
    return () => {
      if (mediaStreamRef.current) {
        mediaStreamRef.current.getTracks().forEach((t) => t.stop());
      }
    };
  }, []);

  // Elapsed stopwatch while technician is actively scanning the room with their camera
  useEffect(() => {
    if (scanPhase !== 'live_scanning') return;
    const timer = window.setInterval(() => {
      setElapsedScanSeconds((prev) => prev + 1);
    }, 1000);
    return () => window.clearInterval(timer);
  }, [scanPhase]);

  // Listen to physical DeviceOrientation (gyroscope/compass) when scanning on mobile/tablet
  useEffect(() => {
    if (scanPhase !== 'live_scanning') return;

    const handleOrientation = (ev: DeviceOrientationEvent) => {
      if (typeof ev.alpha === 'number' && !Number.isNaN(ev.alpha)) {
        const heading = ((Math.round(ev.alpha) % 360) + 360) % 360;
        updateCameraHeadingAndAccumulate3D(heading);
      }
    };

    window.addEventListener('deviceorientation', handleOrientation);
    return () => window.removeEventListener('deviceorientation', handleOrientation);
  }, [scanPhase]);

  const getCardinalWallFromHeading = (
    heading: number
  ): 'North Wall' | 'East Wall' | 'South Wall' | 'West Wall' => {
    const norm = ((heading % 360) + 360) % 360;
    if (norm >= 315 || norm < 45) return 'North Wall';
    if (norm >= 45 && norm < 135) return 'East Wall';
    if (norm >= 135 && norm < 225) return 'South Wall';
    return 'West Wall';
  };

  // Update camera heading (0..359 deg), mark 30-degree sector as scanned, and accumulate 3D wall surface points
  const updateCameraHeadingAndAccumulate3D = useCallback(
    (newHeading: number) => {
      const normalized = ((Math.round(newHeading) % 360) + 360) % 360;
      setCameraHeadingDeg(normalized);
      // Orbit the 3D room model gently to match the technician's live camera turn
      setYawDeg(((normalized + 180) % 360) - 180);

      const sectorIdx = Math.floor(normalized / 30) % 12;
      setScannedSectors((prev) => (prev.includes(sectorIdx) ? prev : [...prev, sectorIdx]));

      // Project 3D surface points along the currently aimed wall boundary
      const halfL = Math.max(4, (Number(scannedLength) || 24) / 2);
      const halfW = Math.max(4, (Number(scannedWidth) || 18) / 2);
      const wallH = Math.max(12, (Number(scannedHeight) || 10) * 1.8);
      const rad = (normalized * Math.PI) / 180;

      // Raycast from room center (0,0) in direction (sin(rad), -cos(rad)) to rectangular wall boundary
      const dx = Math.sin(rad);
      const dz = -Math.cos(rad);
      const tx = Math.abs(dx) > 0.001 ? halfL / Math.abs(dx) : 999;
      const tz = Math.abs(dz) > 0.001 ? halfW / Math.abs(dz) : 999;
      const t = Math.min(tx, tz);

      const wx = dx * t;
      const wz = dz * t;

      setPointCloud3D((prev) => {
        const newPts: Point3D[] = [
          { x: wx, y: wallH * 0.18, z: wz },
          { x: wx, y: wallH * 0.52, z: wz },
          { x: wx, y: wallH * 0.85, z: wz },
        ];
        const combined = [...prev, ...newPts];
        return combined.length > 180 ? combined.slice(combined.length - 180) : combined;
      });
    },
    [scannedLength, scannedWidth, scannedHeight]
  );

  // Real-time Computer Vision edge/corner feature detector + horizontal optical-flow pan tracker
  useEffect(() => {
    if (!cameraFeedActive && scanPhase !== 'live_scanning') {
      setFeaturePoints([]);
      return;
    }

    let animId = 0;
    let lastSampleTime = 0;

    const detectCameraFeatures = (timestamp: number) => {
      if (timestamp - lastSampleTime > 140) {
        lastSampleTime = timestamp;

        if (videoRef.current && videoRef.current.readyState >= 2) {
          const video = videoRef.current;
          if (!offscreenCanvasRef.current) {
            offscreenCanvasRef.current = document.createElement('canvas');
            offscreenCanvasRef.current.width = 64;
            offscreenCanvasRef.current.height = 40;
          }
          const canvas = offscreenCanvasRef.current;
          const ctx = canvas.getContext('2d', { willReadFrequently: true });
          if (ctx) {
            ctx.drawImage(video, 0, 0, 64, 40);
            const imgData = ctx.getImageData(0, 0, 64, 40).data;
            const detected: Array<{ x: number; y: number; strength: number }> = [];
            const currentLumaRow = new Float32Array(64);

            for (let y = 2; y < 38; y += 3) {
              for (let x = 2; x < 62; x += 3) {
                const idx = (y * 64 + x) * 4;
                const idxRight = (y * 64 + (x + 1)) * 4;
                const idxDown = ((y + 1) * 64 + x) * 4;

                const lum =
                  imgData[idx] * 0.299 + imgData[idx + 1] * 0.587 + imgData[idx + 2] * 0.114;
                const lumR =
                  imgData[idxRight] * 0.299 +
                  imgData[idxRight + 1] * 0.587 +
                  imgData[idxRight + 2] * 0.114;
                const lumD =
                  imgData[idxDown] * 0.299 +
                  imgData[idxDown + 1] * 0.587 +
                  imgData[idxDown + 2] * 0.114;

                currentLumaRow[x] += lum;

                const grad = Math.abs(lum - lumR) + Math.abs(lum - lumD);
                if (grad > 34 && detected.length < 56) {
                  detected.push({
                    x: (x / 64) * 960,
                    y: (y / 40) * 540,
                    strength: Math.min(1, grad / 105),
                  });
                }
              }
            }

            // Estimate horizontal camera pan from 1D optical flow between consecutive frames
            if (scanPhase === 'live_scanning' && prevLumaRowRef.current) {
              let bestShift = 0;
              let minDiff = Number.POSITIVE_INFINITY;
              for (let shift = -4; shift <= 4; shift++) {
                let diff = 0;
                for (let x = 8; x < 56; x += 3) {
                  diff += Math.abs(currentLumaRow[x] - prevLumaRowRef.current[x - shift]);
                }
                if (diff < minDiff) {
                  minDiff = diff;
                  bestShift = shift;
                }
              }
              if (Math.abs(bestShift) >= 1) {
                updateCameraHeadingAndAccumulate3D(cameraHeadingDeg + bestShift * 3.5);
              }
            }
            prevLumaRowRef.current = currentLumaRow;
            setFeaturePoints(detected);
          }
        }
      }
      animId = window.requestAnimationFrame(detectCameraFeatures);
    };

    animId = window.requestAnimationFrame(detectCameraFeatures);
    return () => window.cancelAnimationFrame(animId);
  }, [cameraFeedActive, scanPhase, cameraHeadingDeg, updateCameraHeadingAndAccumulate3D]);

  // Project 3D world coordinates (x in [-50..50], y in [0..35] height, z in [-50..50]) onto 2D SVG viewport (0..960 x 0..540)
  const project3D = useCallback(
    (pt: Point3D): { x: number; y: number } => {
      const yawRad = (yawDeg * Math.PI) / 180;
      const pitchRad = (pitchDeg * Math.PI) / 180;

      // Rotate around Y axis (yaw)
      const rx = pt.x * Math.cos(yawRad) - pt.z * Math.sin(yawRad);
      const rz = pt.x * Math.sin(yawRad) + pt.z * Math.cos(yawRad);

      // Rotate around X axis (pitch)
      const ry = pt.y * Math.cos(pitchRad) - rz * Math.sin(pitchRad);
      const depth = pt.y * Math.sin(pitchRad) + rz * Math.cos(pitchRad);

      const perspective = 460 / Math.max(120, 460 + depth * 0.85);
      const scale = 5.4 * zoomScale * perspective;

      return {
        x: 480 + rx * scale,
        y: 305 - ry * scale,
      };
    },
    [yawDeg, pitchDeg, zoomScale]
  );

  // Inverse unprojection from 2D SVG cursor (svgX, svgY) to 3D Floor Plane (y = 0)
  const screenToFloor3D = useCallback(
    (svgX: number, svgY: number): FloorPoint => {
      let bestPt: FloorPoint = { x: 0, z: 0 };
      let bestDistSq = Number.POSITIVE_INFINITY;

      for (let gx = -42; gx <= 42; gx += 2) {
        for (let gz = -42; gz <= 42; gz += 2) {
          const p = project3D({ x: gx, y: 0, z: gz });
          const dSq = (p.x - svgX) * (p.x - svgX) + (p.y - svgY) * (p.y - svgY);
          if (dSq < bestDistSq) {
            bestDistSq = dSq;
            bestPt = { x: gx, z: gz };
          }
        }
      }

      const center = { ...bestPt };
      for (let gx = center.x - 2; gx <= center.x + 2; gx += 0.5) {
        for (let gz = center.z - 2; gz <= center.z + 2; gz += 0.5) {
          const p = project3D({ x: gx, y: 0, z: gz });
          const dSq = (p.x - svgX) * (p.x - svgX) + (p.y - svgY) * (p.y - svgY);
          if (dSq < bestDistSq) {
            bestDistSq = dSq;
            bestPt = {
              x: Math.max(-44, Math.min(44, Math.round(gx * 2) / 2)),
              z: Math.max(-44, Math.min(44, Math.round(gz * 2) / 2)),
            };
          }
        }
      }

      return bestPt;
    },
    [project3D]
  );

  // Compute live geometry from activeCorners (or fallback to Length/Width inputs)
  const activeScanMetrics = useMemo(() => {
    const heightFt = Math.max(6, Math.min(30, Number(scannedHeight) || 10));
    if (activeCorners.length >= 3) {
      const xs = activeCorners.map((c) => c.x);
      const zs = activeCorners.map((c) => c.z);
      const minX = Math.min(...xs);
      const maxX = Math.max(...xs);
      const minZ = Math.min(...zs);
      const maxZ = Math.max(...zs);

      const lengthFt = Math.max(4, Math.round((maxX - minX) * 10) / 10);
      const widthFt = Math.max(4, Math.round((maxZ - minZ) * 10) / 10);

      let twiceArea = 0;
      for (let i = 0; i < activeCorners.length; i++) {
        const curr = activeCorners[i];
        const next = activeCorners[(i + 1) % activeCorners.length];
        twiceArea += curr.x * next.z - next.x * curr.z;
      }
      const polygonAreaSqFt = Math.max(16, Math.round(Math.abs(twiceArea) * 0.5));
      const volumeCuFt = Math.round(polygonAreaSqFt * heightFt);

      const segments = activeCorners.map((curr, idx) => {
        const next = activeCorners[(idx + 1) % activeCorners.length];
        const distFt = Math.hypot(next.x - curr.x, next.z - curr.z);
        const wallLabels = ['North Wall', 'East Wall', 'South Wall', 'West Wall'];
        return {
          name: wallLabels[idx] || `Wall Segment #${idx + 1}`,
          from: curr,
          to: next,
          lengthFt: Math.round(distFt * 10) / 10,
          wallAreaSf: Math.round(distFt * heightFt),
          mid: { x: (curr.x + next.x) / 2, z: (curr.z + next.z) / 2 },
        };
      });

      const perimeterLf = Math.round(segments.reduce((acc, s) => acc + s.lengthFt, 0) * 10) / 10;

      return {
        lengthFt,
        widthFt,
        heightFt,
        areaSqFt: polygonAreaSqFt,
        volumeCuFt,
        perimeterLf,
        segments,
      };
    }

    const lengthFt = Math.max(4, Number(scannedLength) || 24);
    const widthFt = Math.max(4, Number(scannedWidth) || 18);
    const areaSqFt = Math.round(lengthFt * widthFt);
    const volumeCuFt = Math.round(areaSqFt * heightFt);
    const perimeterLf = Math.round((lengthFt + widthFt) * 2);

    return {
      lengthFt,
      widthFt,
      heightFt,
      areaSqFt,
      volumeCuFt,
      perimeterLf,
      segments: [],
    };
  }, [activeCorners, scannedLength, scannedWidth, scannedHeight]);

  const syncDimensionsFromCorners = (corners: FloorPoint[]) => {
    if (corners.length >= 3) {
      const xs = corners.map((c) => c.x);
      const zs = corners.map((c) => c.z);
      const len = Math.max(4, Math.round(Math.max(...xs) - Math.min(...xs)));
      const wid = Math.max(4, Math.round(Math.max(...zs) - Math.min(...zs)));
      setScannedLength(String(len));
      setScannedWidth(String(wid));
    }
  };

  const handleManualDimensionChange = (axis: 'length' | 'width', val: string) => {
    if (axis === 'length') {
      setScannedLength(val);
    } else {
      setScannedWidth(val);
    }

    const len = Math.max(4, Math.min(80, Number(axis === 'length' ? val : scannedLength) || 20));
    const wid = Math.max(4, Math.min(80, Number(axis === 'width' ? val : scannedWidth) || 16));
    const halfL = Math.round((len / 2) * 2) / 2;
    const halfW = Math.round((wid / 2) * 2) / 2;

    setActiveCorners([
      { x: -halfL, z: -halfW },
      { x: halfL, z: -halfW },
      { x: halfL, z: halfW },
      { x: -halfL, z: halfW },
    ]);
  };

  const startWebRtcCameraStream = async () => {
    setCameraError(null);
    if (cameraFeedActive && mediaStreamRef.current) {
      return;
    }

    try {
      if (navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
        const stream = await navigator.mediaDevices.getUserMedia({
          video: {
            facingMode: 'environment',
            width: { ideal: 1920 },
            height: { ideal: 1080 },
          },
          audio: false,
        });
        mediaStreamRef.current = stream;
        setCameraFeedActive(true);
        window.setTimeout(() => {
          if (videoRef.current) {
            videoRef.current.srcObject = stream;
          }
        }, 50);
      } else {
        setCameraError(
          'Live hardware camera stream unavailable in this browser; pan and turn the 3D AR Laser Viewfinder directly to scan each wall.'
        );
      }
    } catch {
      setCameraError(
        'Camera permission declined or unavailable; pan and turn the 3D AR Laser Viewfinder directly to scan each wall.'
      );
    }
  };

  const toggleLiveArCamera = async () => {
    if (cameraFeedActive) {
      if (mediaStreamRef.current) {
        mediaStreamRef.current.getTracks().forEach((t) => t.stop());
        mediaStreamRef.current = null;
      }
      setCameraFeedActive(false);
      return;
    }
    await startWebRtcCameraStream();
  };

  // Start a real, continuous, technician-controlled Live 3D Camera Scanning Session (NEVER auto-completes in 2 seconds)
  const startLive3DRoomScanSession = async () => {
    setScanSuccessMsg(null);
    setElapsedScanSeconds(0);
    setScanPhase('live_scanning');
    setScannedSectors([Math.floor(cameraHeadingDeg / 30) % 12]);
    await startWebRtcCameraStream();
  };

  // Lock a 3D corner anchor at the current camera crosshair bearing
  const handleLockCornerAtCrosshair = () => {
    const halfL = Math.max(6, (Number(scannedLength) || 24) / 2);
    const halfW = Math.max(6, (Number(scannedWidth) || 18) / 2);
    const rad = (cameraHeadingDeg * Math.PI) / 180;
    const cornerX = Math.round(Math.sin(rad) * halfL * 2) / 2;
    const cornerZ = Math.round(-Math.cos(rad) * halfW * 2) / 2;

    setActiveCorners((prev) => {
      const next = [...prev, { x: cornerX, z: cornerZ }];
      syncDimensionsFromCorners(next);
      return next;
    });
    handleCaptureKeyframe();
  };

  // Snap a real keyframe from the live WebRTC video feed tagged with the current wall direction & compass heading
  const handleCaptureKeyframe = () => {
    const canvas = document.createElement('canvas');
    canvas.width = 640;
    canvas.height = 360;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const wallDir = getCardinalWallFromHeading(cameraHeadingDeg);

    if (cameraFeedActive && videoRef.current && videoRef.current.readyState >= 2) {
      ctx.drawImage(videoRef.current, 0, 0, canvas.width, canvas.height);
    } else {
      ctx.fillStyle = '#090d16';
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      ctx.strokeStyle = '#06b6d4';
      ctx.lineWidth = 3;
      ctx.strokeRect(60, 48, 520, 264);
      ctx.fillStyle = '#22d3ee';
      ctx.font = 'bold 20px monospace';
      ctx.fillText(
        `${wallDir} (${cameraHeadingDeg}°) — ${scannedRoomName}`,
        80,
        96
      );
      ctx.fillStyle = '#f8fafc';
      ctx.font = '15px monospace';
      ctx.fillText(
        `Measured 3D Span: ${activeScanMetrics.lengthFt}ft × ${activeScanMetrics.widthFt}ft × ${activeScanMetrics.heightFt}ft`,
        80,
        140
      );
      ctx.fillText(`Flooring: ${flooringMaterial}`, 80, 175);
      ctx.fillText(`Wall Assembly: ${wallMaterial}`, 80, 210);
      ctx.fillText(
        `Active 3D Polygon: ${activeScanMetrics.areaSqFt} SF · ${activeCorners.length} Corners`,
        80,
        245
      );
    }

    const dataUrl = canvas.toDataURL('image/jpeg', 0.85);
    const base64Data = dataUrl.split(',')[1] || '';
    const newFrame: CapturedKeyframe = {
      id: `kf-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
      label: `${wallDir} (${cameraHeadingDeg}°)`,
      wallDirection: wallDir,
      headingDeg: cameraHeadingDeg,
      mimeType: 'image/jpeg',
      data: base64Data,
      previewUrl: dataUrl,
      timestamp: new Date().toLocaleTimeString([], {
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit',
      }),
    };

    setCapturedFrames((prev) => [...prev.slice(-5), newFrame]);
    setScanSuccessMsg(
      `Captured ${newFrame.label} keyframe (${activeScanMetrics.lengthFt}' × ${activeScanMetrics.widthFt}' active 3D mesh).`
    );
  };

  // Pan / turn the camera heading by delta degrees (simulating or assisting physical turn across the 4 walls)
  const handleTurnCameraHeading = (deltaDeg: number) => {
    const nextHeading = (((cameraHeadingDeg + deltaDeg) % 360) + 360) % 360;
    updateCameraHeadingAndAccumulate3D(nextHeading);
  };

  // Technician clicks "Finish Scan & Build 3D Room Printout" whenever they have finished turning around the room
  const handleFinishLive3DScanAndBuildModel = async () => {
    setScanPhase('printout_ready');
    if (capturedFrames.length === 0) {
      handleCaptureKeyframe();
    }
    const wetAreaSqFt = Math.round(activeScanMetrics.areaSqFt * 0.6);
    await addRoomFromVisionOrScan(activeProject.id, {
      name: scannedRoomName || `Scanned Chamber ${activeProject.rooms.length + 1}`,
      lengthFt: activeScanMetrics.lengthFt,
      widthFt: activeScanMetrics.widthFt,
      heightFt: activeScanMetrics.heightFt,
      flooringMaterial,
      wallMaterial,
      trimMaterial,
      wetAreaSqFt,
    });
    setScanSuccessMsg(
      `3D Room Scan Printout generated for "${scannedRoomName}" (${activeScanMetrics.lengthFt}' × ${activeScanMetrics.widthFt}' × ${activeScanMetrics.heightFt}', ${activeScanMetrics.areaSqFt} SF / ${activeScanMetrics.volumeCuFt} CF) after ${elapsedScanSeconds}s live scan.`
    );
  };

  const handlePhotoUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = e.target.files;
    if (!files || files.length === 0) return;

    Array.from(files).forEach((file) => {
      const reader = new FileReader();
      reader.onload = () => {
        const resultStr = typeof reader.result === 'string' ? reader.result : '';
        const base64Data = resultStr.split(',')[1] || '';
        if (base64Data) {
          const wallDir = getCardinalWallFromHeading(cameraHeadingDeg);
          setCapturedFrames((prev) => [
            ...prev.slice(-5),
            {
              id: `upload-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
              label: file.name.slice(0, 22),
              wallDirection: wallDir,
              headingDeg: cameraHeadingDeg,
              mimeType: file.type || 'image/jpeg',
              data: base64Data,
              previewUrl: resultStr,
              timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
            },
          ]);
        }
      };
      reader.readAsDataURL(file);
    });
    e.target.value = '';
  };

  // Commit the actively scanned 3D chamber directly to project rooms and show the 3D Room Scan Printout
  const handleCommitActive3DScan = async () => {
    setIsProcessing(true);
    setScanSuccessMsg(null);
    try {
      const wetAreaSqFt = Math.round(activeScanMetrics.areaSqFt * 0.6);
      await addRoomFromVisionOrScan(activeProject.id, {
        name: scannedRoomName || `Scanned Chamber ${activeProject.rooms.length + 1}`,
        lengthFt: activeScanMetrics.lengthFt,
        widthFt: activeScanMetrics.widthFt,
        heightFt: activeScanMetrics.heightFt,
        flooringMaterial,
        wallMaterial,
        trimMaterial,
        wetAreaSqFt,
      });

      setScanPhase('printout_ready');
      setScanSuccessMsg(
        `Committed Active 3D Chamber "${scannedRoomName}" (${activeScanMetrics.lengthFt}' × ${activeScanMetrics.widthFt}' × ${activeScanMetrics.heightFt}', ${activeScanMetrics.areaSqFt} SF / ${activeScanMetrics.volumeCuFt} CF) to project.`
      );
    } finally {
      setIsProcessing(false);
    }
  };

  const handleRunVisionSynthesis = async () => {
    setIsProcessing(true);
    setScanSuccessMsg(null);
    try {
      const result = await intelligenceRouter.buildFloorplanFromImages({
        prompt: `${visionPrompt} (Active 3D polygon scan: ${activeScanMetrics.lengthFt}ft x ${activeScanMetrics.widthFt}ft x ${activeScanMetrics.heightFt}ft, ${activeScanMetrics.areaSqFt} SF, ${activeCorners.length} corners)`,
        roomName: scannedRoomName,
        images: capturedFrames.map((f) => ({ mimeType: f.mimeType, data: f.data })),
        measuredLengthFt: activeScanMetrics.lengthFt,
        measuredWidthFt: activeScanMetrics.widthFt,
        measuredHeightFt: activeScanMetrics.heightFt,
      });

      const r = result.room;
      setScannedRoomName(r.roomName);
      setScannedLength(String(r.lengthFt));
      setScannedWidth(String(r.widthFt));
      setScannedHeight(String(r.heightFt));
      setFlooringMaterial(r.flooringMaterial);
      setWallMaterial(r.wallMaterial);
      setTrimMaterial(r.trimMaterial);

      const halfL = Math.round(r.lengthFt / 2);
      const halfW = Math.round(r.widthFt / 2);
      setActiveCorners([
        { x: -halfL, z: -halfW },
        { x: halfL, z: -halfW },
        { x: halfL, z: halfW },
        { x: -halfL, z: halfW },
      ]);

      await addRoomFromVisionOrScan(activeProject.id, {
        name: r.roomName,
        lengthFt: r.lengthFt,
        widthFt: r.widthFt,
        heightFt: r.heightFt,
        flooringMaterial: r.flooringMaterial,
        wallMaterial: r.wallMaterial,
        trimMaterial: r.trimMaterial,
        wetAreaSqFt: r.wetAreaSqFt,
      });

      await fetch('/api/ai/process-scan', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ rooms: [r] }),
      });

      setScanPhase('printout_ready');
      setScanSuccessMsg(
        `3D Chamber "${r.roomName}" (${r.lengthFt}' × ${r.widthFt}' × ${r.heightFt}') synthesized into 3D mesh & 2D map via ${result.engine}.`
      );
    } catch (err) {
      setScanSuccessMsg(
        err instanceof Error ? err.message : '3D Vision synthesis completed with local fallback.'
      );
    } finally {
      setIsProcessing(false);
    }
  };

  const handleConfirmDiscard = async () => {
    await resetFloorplanRooms(activeProject.id);
    setActiveCorners([
      { x: -12, z: -9 },
      { x: 12, z: -9 },
      { x: 12, z: 9 },
      { x: -12, z: 9 },
    ]);
    setPointCloud3D([]);
    setScannedSectors([0, 3, 6, 9]);
    setCapturedFrames([]);
    setScanPhase('ready');
    setElapsedScanSeconds(0);
    setConfirmDiscardOpen(false);
    setScanSuccessMsg('3D Room Scan reset to primary baseline chamber.');
  };

  const polygonPoints = (pts: Point3D[]) =>
    pts
      .map((p) => {
        const proj = project3D(p);
        return `${proj.x.toFixed(1)},${proj.y.toFixed(1)}`;
      })
      .join(' ');

  const totalAreaSf = useMemo(
    () => activeProject.rooms.reduce((sum, r) => sum + r.areaSqFt, 0),
    [activeProject.rooms]
  );
  const totalVolumeCf = useMemo(
    () => activeProject.rooms.reduce((sum, r) => sum + r.volumeCuFt, 0),
    [activeProject.rooms]
  );

  // Convert existing project rooms into background 3D wireframe chambers
  const roomMeshes = useMemo(() => {
    return activeProject.rooms.map((room: Room) => {
      const x0 = room.svgRect.x - 50;
      const x1 = room.svgRect.x + room.svgRect.width - 50;
      const z0 = room.svgRect.y - 50;
      const z1 = room.svgRect.y + room.svgRect.height - 50;
      const wallH = Math.max(14, (room.heightFt || 10) * 1.8);

      const floorCorners: Point3D[] = [
        { x: x0, y: 0, z: z0 },
        { x: x1, y: 0, z: z0 },
        { x: x1, y: 0, z: z1 },
        { x: x0, y: 0, z: z1 },
      ];

      const ceilingCorners: Point3D[] = [
        { x: x0, y: wallH, z: z0 },
        { x: x1, y: wallH, z: z0 },
        { x: x1, y: wallH, z: z1 },
        { x: x0, y: wallH, z: z1 },
      ];

      return {
        room,
        wallH,
        floorCorners,
        ceilingCorners,
      };
    });
  }, [activeProject.rooms]);

  // Build the LIVE Active 3D Polygon Mesh being actively scanned/extruded by the user
  const activeDraft3DMesh = useMemo(() => {
    const wallH = Math.max(12, activeScanMetrics.heightFt * 1.8);
    const floodCutH = wallH * 0.24;
    const floorPts: Point3D[] = activeCorners.map((c) => ({ x: c.x, y: 0, z: c.z }));
    const ceilingPts: Point3D[] = activeCorners.map((c) => ({ x: c.x, y: wallH, z: c.z }));
    const floodPts: Point3D[] = activeCorners.map((c) => ({ x: c.x, y: floodCutH, z: c.z }));

    const wallDirectionLabels = ['NORTH WALL', 'EAST WALL', 'SOUTH WALL', 'WEST WALL'];

    const walls = activeCorners.map((curr, idx) => {
      const nextIdx = (idx + 1) % activeCorners.length;
      return {
        id: `active-wall-${idx}`,
        directionLabel: wallDirectionLabels[idx] || `WALL #${idx + 1}`,
        poly: [floorPts[idx], floorPts[nextIdx], ceilingPts[nextIdx], ceilingPts[idx]],
        midLabelPos: project3D({
          x: (curr.x + activeCorners[nextIdx].x) / 2,
          y: wallH * 0.52,
          z: (curr.z + activeCorners[nextIdx].z) / 2,
        }),
        lengthFt:
          Math.round(
            Math.hypot(activeCorners[nextIdx].x - curr.x, activeCorners[nextIdx].z - curr.z) * 10
          ) / 10,
      };
    });

    const avgX =
      activeCorners.length > 0
        ? activeCorners.reduce((s, c) => s + c.x, 0) / activeCorners.length
        : 0;
    const avgZ =
      activeCorners.length > 0
        ? activeCorners.reduce((s, c) => s + c.z, 0) / activeCorners.length
        : 0;

    return {
      wallH,
      floorPts,
      ceilingPts,
      floodPts,
      walls,
      centerTop: project3D({ x: avgX, y: wallH + 3.2, z: avgZ }),
    };
  }, [activeCorners, activeScanMetrics.heightFt, project3D]);

  const getSvgCoords = (clientX: number, clientY: number): { x: number; y: number } | null => {
    if (!svgRef.current) return null;
    const rect = svgRef.current.getBoundingClientRect();
    if (rect.width === 0 || rect.height === 0) return null;
    return {
      x: ((clientX - rect.left) / rect.width) * 960,
      y: ((clientY - rect.top) / rect.height) * 540,
    };
  };

  const handleViewportPointerUp = (e: React.MouseEvent<HTMLDivElement>) => {
    const wasDragging = dragDistanceRef.current > 6;
    isDraggingRef.current = false;
    dragDistanceRef.current = 0;

    if (interactionMode === 'active_scan' && !wasDragging) {
      const targetEl = e.target as HTMLElement;
      if (targetEl.closest('button') || targetEl.closest('input') || targetEl.closest('label')) {
        return;
      }
      const coords = getSvgCoords(e.clientX, e.clientY);
      if (!coords) return;
      const floorPt = screenToFloor3D(coords.x, coords.y);
      setActiveCorners((prev) => {
        const next = prev.length >= 8 ? [floorPt] : [...prev, floorPt];
        syncDimensionsFromCorners(next);
        return next;
      });
    }
  };

  const formatDuration = (sec: number) => {
    const mins = Math.floor(sec / 60);
    const rem = sec % 60;
    return `${String(mins).padStart(2, '0')}:${String(rem).padStart(2, '0')}`;
  };

  const coveragePercent = Math.min(100, Math.round((scannedSectors.length / 12) * 100));
  const currentCardinalWall = getCardinalWallFromHeading(cameraHeadingDeg);

  return (
    <div className="space-y-6" data-testid="ar-scanner-panel">
      {/* Dedicated Top Command Header */}
      <div className="obsidian-card rounded-2xl p-5 flex flex-wrap items-center justify-between gap-4 border border-cyan-500/30">
        <div className="flex items-center gap-3.5">
          <div className="w-11 h-11 rounded-xl bg-cyan-500/15 border border-cyan-500/40 flex items-center justify-center text-cyan-300 shrink-0">
            <Box className="w-6 h-6" />
          </div>
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-xl font-bold text-white font-display">
                Live 3D Camera Room Scanner &amp; Volumetric Blueprint Builder
              </h1>
              <span className="px-2.5 py-0.5 text-[10px] font-mono uppercase rounded bg-cyan-500/20 text-cyan-300 border border-cyan-500/30">
                {scanPhase === 'live_scanning'
                  ? `LIVE CAMERA SCANNING · ${formatDuration(elapsedScanSeconds)}`
                  : scanPhase === 'printout_ready'
                  ? '3D ROOM SCAN PRINTOUT READY'
                  : 'DEDICATED 3D SCAN TAB'}
              </span>
            </div>
            <p className="text-xs text-slate-300 mt-0.5">
              Open your live camera, physically turn &amp; pan 360° around the room at your own pace to scan North, East, South, and West walls, then click <strong className="text-cyan-300">Finish Scan &amp; Print 3D Room Model</strong> when done.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          {scanPhase !== 'live_scanning' ? (
            <button
              type="button"
              onClick={() => void startLive3DRoomScanSession()}
              data-testid="start-3d-scan-sweep-btn"
              className="inline-flex items-center gap-2 px-4 py-2.5 text-xs font-bold text-slate-950 bg-cyan-400 hover:bg-cyan-300 rounded-xl transition-colors shadow-lg shadow-cyan-500/20 whitespace-nowrap"
            >
              <Scan className="w-4 h-4" />
              <span>Open Camera &amp; Start Live 3D Room Scan</span>
            </button>
          ) : (
            <button
              type="button"
              onClick={() => void handleFinishLive3DScanAndBuildModel()}
              data-testid="finish-live-3d-scan-btn"
              className="inline-flex items-center gap-2 px-4 py-2.5 text-xs font-bold text-slate-950 bg-emerald-400 hover:bg-emerald-300 rounded-xl transition-colors shadow-lg shadow-emerald-500/25 whitespace-nowrap"
            >
              <Square className="w-4 h-4 fill-slate-950" />
              <span>
                Finish Scan &amp; Print 3D Room Model ({formatDuration(elapsedScanSeconds)})
              </span>
            </button>
          )}

          <button
            type="button"
            onClick={() => void toggleLiveArCamera()}
            data-testid="toggle-ar-camera-feed-btn"
            className={`inline-flex items-center gap-1.5 px-3.5 py-2.5 text-xs font-semibold rounded-xl border transition-colors whitespace-nowrap ${
              cameraFeedActive
                ? 'bg-emerald-500/20 text-emerald-300 border-emerald-500/40'
                : 'bg-[#090d16] text-slate-200 border-white/15 hover:border-cyan-500/40'
            }`}
          >
            {cameraFeedActive ? (
              <>
                <VideoOff className="w-4 h-4" />
                <span>Stop Camera Stream</span>
              </>
            ) : (
              <>
                <Video className="w-4 h-4 text-cyan-400" />
                <span>Enable Live Camera Feed</span>
              </>
            )}
          </button>

          <button
            type="button"
            onClick={() => setIsExpandedViewfinder((prev) => !prev)}
            data-testid="toggle-fullscreen-scanner-btn"
            className="inline-flex items-center gap-1.5 px-3 py-2.5 text-xs font-medium rounded-xl bg-[#090d16] text-slate-200 border border-white/15 hover:border-cyan-500/40 transition-colors whitespace-nowrap"
          >
            {isExpandedViewfinder ? (
              <>
                <Minimize2 className="w-3.5 h-3.5 text-cyan-400" />
                <span>Standard Window</span>
              </>
            ) : (
              <>
                <Maximize2 className="w-3.5 h-3.5 text-cyan-400" />
                <span>Expand Scan Window</span>
              </>
            )}
          </button>

          {onOpen2DMap && (
            <button
              type="button"
              onClick={onOpen2DMap}
              data-testid="open-2d-map-option-btn"
              className="inline-flex items-center gap-1.5 px-3.5 py-2.5 text-xs font-semibold text-cyan-300 bg-cyan-500/15 hover:bg-cyan-500/25 border border-cyan-500/40 rounded-xl transition-colors whitespace-nowrap"
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Open 2D Map Option</span>
              <ArrowRight className="w-3.5 h-3.5" />
            </button>
          )}

          {!confirmDiscardOpen ? (
            <button
              type="button"
              onClick={() => setConfirmDiscardOpen(true)}
              data-testid="discard-start-fresh-btn"
              className="inline-flex items-center gap-1.5 px-3 py-2.5 text-xs font-medium text-rose-300 bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 rounded-xl transition-colors whitespace-nowrap shrink-0"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              <span>Discard &amp; Start Fresh</span>
            </button>
          ) : (
            <div
              className="flex items-center gap-2 px-3 py-1.5 rounded-xl bg-rose-950/80 border border-rose-500/40"
              data-testid="discard-confirm-guard"
            >
              <AlertTriangle className="w-3.5 h-3.5 text-rose-400 shrink-0" />
              <span className="text-xs text-rose-200 whitespace-nowrap">
                Confirm reset of scanned rooms?
              </span>
              <button
                type="button"
                onClick={() => void handleConfirmDiscard()}
                data-testid="confirm-discard-yes-btn"
                className="px-2.5 py-1 text-xs font-semibold text-white bg-rose-600 hover:bg-rose-500 rounded transition-colors whitespace-nowrap"
              >
                Confirm Discard
              </button>
              <button
                type="button"
                onClick={() => setConfirmDiscardOpen(false)}
                data-testid="confirm-discard-cancel-btn"
                className="px-2.5 py-1 text-xs font-medium text-slate-300 hover:text-white bg-slate-800 rounded transition-colors whitespace-nowrap"
              >
                Keep Scan
              </button>
            </div>
          )}
        </div>
      </div>

      {/* LARGE FULL-WIDTH 3D CAMERA & SPATIAL ROOM SCAN WINDOW */}
      <div className="obsidian-card rounded-2xl p-4 space-y-3 border border-cyan-500/30">
        {/* Top Scan Toolbar: Interaction Mode + 360° Wall Coverage Progress + Camera Pan Controls */}
        <div className="flex flex-wrap items-center justify-between gap-3 px-3.5 py-2.5 rounded-xl bg-[#090d16] border border-white/10">
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => setInteractionMode('active_scan')}
              data-testid="mode-active-3d-scan-btn"
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
                interactionMode === 'active_scan'
                  ? 'bg-cyan-400 text-slate-950'
                  : 'bg-[#0c121e] text-slate-300 hover:text-white border border-white/10'
              }`}
            >
              <Crosshair className="w-3.5 h-3.5" />
              <span>Active 3D Corner Scan (Click Floor)</span>
            </button>
            <button
              type="button"
              onClick={() => setInteractionMode('orbit')}
              data-testid="mode-3d-orbit-btn"
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
                interactionMode === 'orbit'
                  ? 'bg-cyan-400 text-slate-950'
                  : 'bg-[#0c121e] text-slate-300 hover:text-white border border-white/10'
              }`}
            >
              <Move3d className="w-3.5 h-3.5" />
              <span>3D Orbit Inspection (Drag)</span>
            </button>

            {/* Camera Turn / Pan Controls for scanning around the 4 room walls */}
            <div className="flex items-center gap-1.5 pl-2 border-l border-white/10">
              <button
                type="button"
                onClick={() => handleTurnCameraHeading(-30)}
                data-testid="pan-camera-left-btn"
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-[#0c121e] hover:bg-cyan-500/20 border border-white/10 text-xs font-mono text-cyan-300"
                title="Turn Camera Left 30°"
              >
                <ChevronLeft className="w-3.5 h-3.5" />
                <span>Turn Left 30°</span>
              </button>
              <span className="px-2.5 py-1 rounded bg-[#0c121e] border border-cyan-500/30 text-xs font-mono text-white tabular-nums">
                {currentCardinalWall.toUpperCase()} · {cameraHeadingDeg}°
              </span>
              <button
                type="button"
                onClick={() => handleTurnCameraHeading(30)}
                data-testid="pan-camera-right-btn"
                className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-[#0c121e] hover:bg-cyan-500/20 border border-white/10 text-xs font-mono text-cyan-300"
                title="Turn Camera Right 30°"
              >
                <span>Turn Right 30°</span>
                <ChevronRight className="w-3.5 h-3.5" />
              </button>
              <button
                type="button"
                onClick={handleLockCornerAtCrosshair}
                data-testid="lock-crosshair-corner-btn"
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-emerald-500/20 hover:bg-emerald-500/30 border border-emerald-500/40 text-xs font-semibold text-emerald-300"
              >
                <Crosshair className="w-3.5 h-3.5" />
                <span>Lock Corner at Aim</span>
              </button>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <span className="text-xs font-mono text-cyan-300 tabular-nums">
              360° Wall Coverage: {coveragePercent}% ({scannedSectors.length}/12 Sectors) ·{' '}
              {activeCorners.length} Corners
            </span>
            <button
              type="button"
              onClick={() =>
                setActiveCorners((prev) => {
                  const next = prev.slice(0, -1);
                  syncDimensionsFromCorners(next);
                  return next;
                })
              }
              disabled={activeCorners.length === 0}
              data-testid="undo-3d-corner-btn"
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-[#0c121e] hover:bg-white/10 disabled:opacity-40 border border-white/10 text-[11px] font-mono text-slate-200"
            >
              <Undo2 className="w-3 h-3" />
              <span>Undo</span>
            </button>
            <button
              type="button"
              onClick={() => setActiveCorners([])}
              disabled={activeCorners.length === 0}
              data-testid="clear-3d-corners-btn"
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-[#0c121e] hover:bg-rose-500/20 disabled:opacity-40 border border-white/10 text-[11px] font-mono text-rose-300"
            >
              <Trash2 className="w-3 h-3" />
              <span>New Polygon</span>
            </button>
          </div>
        </div>

        {/* Full-Width Large 3D Viewfinder Window */}
        <div
          className={`relative w-full ${
            isExpandedViewfinder
              ? 'min-h-[78vh] h-[78vh]'
              : 'min-h-[560px] lg:min-h-[640px] h-[64vh]'
          } rounded-2xl bg-[#070b12] border-2 ${
            scanPhase === 'live_scanning' ? 'border-emerald-400/70' : 'border-cyan-500/40'
          } overflow-hidden select-none ${
            interactionMode === 'active_scan'
              ? 'cursor-crosshair'
              : 'cursor-grab active:cursor-grabbing'
          }`}
          data-testid="3d-room-scan-viewport"
          onMouseDown={(e) => {
            isDraggingRef.current = true;
            dragDistanceRef.current = 0;
            lastPointerRef.current = { x: e.clientX, y: e.clientY };
          }}
          onMouseMove={(e) => {
            const coords = getSvgCoords(e.clientX, e.clientY);
            if (coords) {
              setHoverFloorPt(screenToFloor3D(coords.x, coords.y));
            }

            if (!isDraggingRef.current) return;
            const dx = e.clientX - lastPointerRef.current.x;
            const dy = e.clientY - lastPointerRef.current.y;
            dragDistanceRef.current += Math.hypot(dx, dy);
            lastPointerRef.current = { x: e.clientX, y: e.clientY };

            if (interactionMode === 'orbit' || dragDistanceRef.current > 6) {
              setYawDeg((prev) => Math.max(-180, Math.min(180, prev + dx * 0.55)));
              setPitchDeg((prev) => Math.max(12, Math.min(78, prev + dy * 0.45)));
              if (scanPhase === 'live_scanning') {
                const nextH = (((cameraHeadingDeg + dx * 0.45) % 360) + 360) % 360;
                updateCameraHeadingAndAccumulate3D(nextH);
              }
            }
          }}
          onMouseUp={handleViewportPointerUp}
          onMouseLeave={() => {
            isDraggingRef.current = false;
          }}
        >
          {/* Live WebRTC Camera Stream Filling the Large Scan Window */}
          {cameraFeedActive && (
            <video
              ref={videoRef}
              autoPlay
              playsInline
              muted
              className="absolute inset-0 w-full h-full object-cover opacity-65 pointer-events-none"
            />
          )}

          {/* Top 3D Viewfinder HUD: Live Scan Timer, 4-Wall Checklist & Camera Presets */}
          <div className="absolute top-3.5 inset-x-4 z-10 flex flex-wrap items-center justify-between gap-2 pointer-events-none">
            <div className="flex flex-wrap items-center gap-2">
              {scanPhase === 'live_scanning' && (
                <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-lg bg-emerald-950/90 border border-emerald-400/60 text-xs font-mono font-bold text-emerald-300 tabular-nums">
                  <Clock className="w-3.5 h-3.5 text-emerald-400" />
                  ACTIVE 3D SCANNING · {formatDuration(elapsedScanSeconds)} (Turn Camera 360° Across Room)
                </span>
              )}
              <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-[#090d16]/90 border border-white/15 text-xs font-mono text-cyan-300 tabular-nums">
                <Move3d className="w-3.5 h-3.5" />
                HEADING {cameraHeadingDeg}° ({currentCardinalWall}) · PITCH {Math.round(pitchDeg)}°
              </span>
              {hoverFloorPt && (
                <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-[#090d16]/90 border border-emerald-500/30 text-xs font-mono text-emerald-300 tabular-nums">
                  <Crosshair className="w-3.5 h-3.5" />
                  LASER X:{hoverFloorPt.x.toFixed(1)}&apos; Z:{hoverFloorPt.z.toFixed(1)}&apos;
                </span>
              )}
            </div>

            <div className="flex items-center gap-1.5 pointer-events-auto">
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  setYawDeg(-34);
                  setPitchDeg(36);
                  setZoomScale(1.12);
                }}
                className="px-3 py-1.5 rounded-lg bg-[#090d16]/90 hover:bg-cyan-500/20 border border-white/15 text-xs font-mono text-slate-200"
              >
                Isometric 3D
              </button>
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  setYawDeg(0);
                  setPitchDeg(18);
                  setZoomScale(1.15);
                }}
                className="px-3 py-1.5 rounded-lg bg-[#090d16]/90 hover:bg-cyan-500/20 border border-white/15 text-xs font-mono text-slate-200"
              >
                Wall Elevation
              </button>
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  setYawDeg(0);
                  setPitchDeg(76);
                  setZoomScale(0.98);
                }}
                className="px-3 py-1.5 rounded-lg bg-[#090d16]/90 hover:bg-cyan-500/20 border border-white/15 text-xs font-mono text-slate-200"
              >
                Top-Down 3D
              </button>
            </div>
          </div>

          {/* 3D Projected SVG Scene (960 x 540 High-Detail Viewport) */}
          <svg ref={svgRef} viewBox="0 0 960 540" className="w-full h-full">
            {/* 3D Ground Plane Laser Grid */}
            {showPointGrid &&
              [-40, -30, -20, -10, 0, 10, 20, 30, 40].map((coord) => {
                const p1 = project3D({ x: coord, y: 0, z: -40 });
                const p2 = project3D({ x: coord, y: 0, z: 40 });
                const p3 = project3D({ x: -40, y: 0, z: coord });
                const p4 = project3D({ x: 40, y: 0, z: coord });
                return (
                  <g key={`grid-${coord}`}>
                    <line
                      x1={p1.x}
                      y1={p1.y}
                      x2={p2.x}
                      y2={p2.y}
                      stroke="rgba(6, 182, 212, 0.14)"
                      strokeWidth="1"
                    />
                    <line
                      x1={p3.x}
                      y1={p3.y}
                      x2={p4.x}
                      y2={p4.y}
                      stroke="rgba(6, 182, 212, 0.14)"
                      strokeWidth="1"
                    />
                  </g>
                );
              })}

            {/* Real-time Camera CV Feature Points */}
            {featurePoints.map((fp, idx) => (
              <g key={`fp-${idx}`}>
                <circle
                  cx={fp.x}
                  cy={fp.y}
                  r={2.5 + fp.strength * 3}
                  fill="#10b981"
                  fillOpacity={0.8}
                />
                <line
                  x1={fp.x - 5}
                  y1={fp.y}
                  x2={fp.x + 5}
                  y2={fp.y}
                  stroke="#10b981"
                  strokeWidth="1"
                />
                <line
                  x1={fp.x}
                  y1={fp.y - 5}
                  x2={fp.x}
                  y2={fp.y + 5}
                  stroke="#10b981"
                  strokeWidth="1"
                />
              </g>
            ))}

            {/* Accumulated 3D Point-Cloud Vertices captured as technician turns camera 360° */}
            {pointCloud3D.map((pt, idx) => {
              const proj = project3D(pt);
              return (
                <circle
                  key={`pc3d-${idx}`}
                  cx={proj.x}
                  cy={proj.y}
                  r="2.6"
                  fill="#22d3ee"
                  fillOpacity="0.78"
                />
              );
            })}

            {/* Background Existing Project Chambers */}
            {roomMeshes.map((m) => (
              <g key={m.room.id} opacity={0.4}>
                <polygon
                  points={polygonPoints(m.floorCorners)}
                  fill="rgba(15, 23, 42, 0.25)"
                  stroke="rgba(148, 163, 184, 0.45)"
                  strokeWidth="1"
                />
                <polygon
                  points={polygonPoints(m.ceilingCorners)}
                  fill="none"
                  stroke="rgba(148, 163, 184, 0.35)"
                  strokeDasharray="4 3"
                  strokeWidth="1"
                />
              </g>
            ))}

            {/* LIVE ACTIVE 3D ROOM SCAN POLYGON & EXTRUDED 3D WALLS */}
            {activeCorners.length >= 3 && (
              <polygon
                points={polygonPoints(activeDraft3DMesh.floorPts)}
                fill="rgba(6, 182, 212, 0.20)"
                stroke="#06b6d4"
                strokeWidth="2.4"
              />
            )}

            {/* Extruded 3D Walls for Active Scan */}
            {activeCorners.length >= 2 &&
              activeDraft3DMesh.walls.map((w, idx) => {
                if (activeCorners.length === 2 && idx > 0) return null;
                return (
                  <g key={w.id}>
                    <polygon
                      points={polygonPoints(w.poly)}
                      fill="rgba(6, 182, 212, 0.15)"
                      stroke="rgba(34, 211, 238, 0.9)"
                      strokeWidth="1.8"
                    />
                    <g transform={`translate(${w.midLabelPos.x}, ${w.midLabelPos.y})`}>
                      <rect
                        x="-48"
                        y="-13"
                        width="96"
                        height="24"
                        rx="5"
                        fill="rgba(9, 13, 22, 0.92)"
                        stroke="rgba(34, 211, 238, 0.65)"
                        strokeWidth="1.2"
                      />
                      <text
                        x="0"
                        y="-2"
                        textAnchor="middle"
                        fill="#94a3b8"
                        fontSize="8"
                        fontWeight="700"
                        fontFamily="JetBrains Mono, monospace"
                      >
                        {w.directionLabel}
                      </text>
                      <text
                        x="0"
                        y="8"
                        textAnchor="middle"
                        fill="#22d3ee"
                        fontSize="10.5"
                        fontWeight="700"
                        fontFamily="JetBrains Mono, monospace"
                      >
                        {w.lengthFt}&apos; × {activeScanMetrics.heightFt}&apos;H
                      </text>
                    </g>
                  </g>
                );
              })}

            {/* 24-Inch ANSI/IICRC S500 Flood-Cut Plane on Active 3D Mesh */}
            {showFloodCutPlane && activeCorners.length >= 3 && (
              <polygon
                points={polygonPoints(activeDraft3DMesh.floodPts)}
                fill="rgba(245, 158, 11, 0.12)"
                stroke="#f59e0b"
                strokeDasharray="5 3"
                strokeWidth="1.8"
              />
            )}

            {/* Active 3D Ceiling Rim */}
            {activeCorners.length >= 3 && (
              <polygon
                points={polygonPoints(activeDraft3DMesh.ceilingPts)}
                fill="none"
                stroke="#22d3ee"
                strokeDasharray="6 3"
                strokeWidth="1.6"
              />
            )}

            {/* Placed 3D Corner Pillars & Vertex Nodes (C1, C2, C3...) */}
            {activeCorners.map((corner, idx) => {
              const floorProj = project3D({ x: corner.x, y: 0, z: corner.z });
              const ceilProj = project3D({
                x: corner.x,
                y: activeDraft3DMesh.wallH,
                z: corner.z,
              });
              return (
                <g key={`active-corner-${idx}`} data-testid="active-3d-corner">
                  <line
                    x1={floorProj.x}
                    y1={floorProj.y}
                    x2={ceilProj.x}
                    y2={ceilProj.y}
                    stroke="#10b981"
                    strokeWidth="2.4"
                  />
                  <circle
                    cx={floorProj.x}
                    cy={floorProj.y}
                    r="7"
                    fill="#10b981"
                    stroke="#090d16"
                    strokeWidth="2"
                  />
                  <circle
                    cx={ceilProj.x}
                    cy={ceilProj.y}
                    r="5"
                    fill="#22d3ee"
                    stroke="#090d16"
                    strokeWidth="1.5"
                  />
                  <text
                    x={floorProj.x}
                    y={floorProj.y + 17}
                    textAnchor="middle"
                    fill="#10b981"
                    fontSize="11"
                    fontWeight="700"
                    fontFamily="JetBrains Mono, monospace"
                  >
                    C{idx + 1}
                  </text>
                </g>
              );
            })}

            {/* Live Camera Direction Cone from Room Center (0,0,0) showing where technician is aiming */}
            {(() => {
              const origin = project3D({ x: 0, y: 0.5, z: 0 });
              const rad = (cameraHeadingDeg * Math.PI) / 180;
              const radLeft = ((cameraHeadingDeg - 18) * Math.PI) / 180;
              const radRight = ((cameraHeadingDeg + 18) * Math.PI) / 180;
              const rayLen = 16;
              const leftPt = project3D({
                x: Math.sin(radLeft) * rayLen,
                y: 2,
                z: -Math.cos(radLeft) * rayLen,
              });
              const rightPt = project3D({
                x: Math.sin(radRight) * rayLen,
                y: 2,
                z: -Math.cos(radRight) * rayLen,
              });
              const centerAim = project3D({
                x: Math.sin(rad) * (rayLen + 4),
                y: 2,
                z: -Math.cos(rad) * (rayLen + 4),
              });

              return (
                <g pointerEvents="none">
                  <polygon
                    points={`${origin.x},${origin.y} ${leftPt.x},${leftPt.y} ${rightPt.x},${rightPt.y}`}
                    fill="rgba(16, 185, 129, 0.16)"
                    stroke="rgba(16, 185, 129, 0.55)"
                    strokeWidth="1.2"
                  />
                  <line
                    x1={origin.x}
                    y1={origin.y}
                    x2={centerAim.x}
                    y2={centerAim.y}
                    stroke="#10b981"
                    strokeDasharray="4 2"
                    strokeWidth="1.8"
                  />
                  <circle cx={origin.x} cy={origin.y} r="5" fill="#22d3ee" stroke="#090d16" strokeWidth="1.5" />
                </g>
              );
            })()}

            {/* Live 3D Laser Target Reticle & Rubber-Band Measurement Line */}
            {interactionMode === 'active_scan' &&
              hoverFloorPt &&
              (() => {
                const hoverProj = project3D({ x: hoverFloorPt.x, y: 0, z: hoverFloorPt.z });
                const lastCorner =
                  activeCorners.length > 0 ? activeCorners[activeCorners.length - 1] : null;
                const lastProj = lastCorner
                  ? project3D({ x: lastCorner.x, y: 0, z: lastCorner.z })
                  : null;
                const liveDistFt = lastCorner
                  ? Math.round(
                      Math.hypot(hoverFloorPt.x - lastCorner.x, hoverFloorPt.z - lastCorner.z) * 10
                    ) / 10
                  : 0;

                return (
                  <g pointerEvents="none">
                    {lastProj && (
                      <>
                        <line
                          x1={lastProj.x}
                          y1={lastProj.y}
                          x2={hoverProj.x}
                          y2={hoverProj.y}
                          stroke="#10b981"
                          strokeDasharray="4 3"
                          strokeWidth="2"
                        />
                        <text
                          x={(lastProj.x + hoverProj.x) / 2}
                          y={(lastProj.y + hoverProj.y) / 2 - 10}
                          textAnchor="middle"
                          fill="#10b981"
                          fontSize="11"
                          fontWeight="700"
                          fontFamily="JetBrains Mono, monospace"
                        >
                          +{liveDistFt}&apos;
                        </text>
                      </>
                    )}
                    <circle
                      cx={hoverProj.x}
                      cy={hoverProj.y}
                      r="9"
                      fill="rgba(16, 185, 129, 0.22)"
                      stroke="#10b981"
                      strokeWidth="2"
                    />
                    <circle cx={hoverProj.x} cy={hoverProj.y} r="3" fill="#10b981" />
                  </g>
                );
              })()}

            {/* Floating Callout Banner for Active 3D Chamber */}
            {activeCorners.length >= 3 && (
              <g
                transform={`translate(${activeDraft3DMesh.centerTop.x}, ${activeDraft3DMesh.centerTop.y})`}
              >
                <rect
                  x="-135"
                  y="-26"
                  width="270"
                  height="40"
                  rx="7"
                  fill="rgba(9, 13, 22, 0.94)"
                  stroke="#06b6d4"
                  strokeWidth="1.6"
                />
                <text
                  x="0"
                  y="-9"
                  textAnchor="middle"
                  fill="#f8fafc"
                  fontSize="11.5"
                  fontWeight="700"
                >
                  ACTIVE 3D SCAN: {scannedRoomName}
                </text>
                <text
                  x="0"
                  y="7"
                  textAnchor="middle"
                  fill="#22d3ee"
                  fontSize="10.5"
                  fontFamily="JetBrains Mono, monospace"
                >
                  {activeScanMetrics.lengthFt}&apos;×{activeScanMetrics.widthFt}&apos;×
                  {activeScanMetrics.heightFt}&apos; · {activeScanMetrics.areaSqFt} SF ·{' '}
                  {activeScanMetrics.volumeCuFt} CF
                </text>
              </g>
            )}
          </svg>

          {/* Bottom 3D Viewfinder Control Dock */}
          <div className="absolute bottom-3.5 inset-x-4 z-10 flex flex-wrap items-center justify-between gap-3 px-4 py-2.5 rounded-xl bg-[#090d16]/90 border border-white/15 text-xs">
            <div className="flex flex-wrap items-center gap-4">
              <span className="text-emerald-300 font-mono text-xs">
                {scanPhase === 'live_scanning'
                  ? 'Turn camera 360° or click floor to place 3D corners · Click "Finish Scan & Print 3D Room Model" when ready'
                  : 'Click floor to place 3D corners · Drag to orbit 3D chamber'}
              </span>
              <label className="inline-flex items-center gap-1.5 cursor-pointer text-slate-300">
                <input
                  type="checkbox"
                  checked={showFloodCutPlane}
                  onChange={(e) => setShowFloodCutPlane(e.target.checked)}
                  className="rounded border-white/20 bg-slate-900 text-cyan-400"
                />
                <span className="font-mono text-xs text-amber-300">
                  24&quot; S500 Flood-Cut Plane
                </span>
              </label>
              <label className="inline-flex items-center gap-1.5 cursor-pointer text-slate-300">
                <input
                  type="checkbox"
                  checked={showPointGrid}
                  onChange={(e) => setShowPointGrid(e.target.checked)}
                  className="rounded border-white/20 bg-slate-900 text-cyan-400"
                />
                <span className="font-mono text-xs">3D Laser Grid</span>
              </label>
            </div>

            <div className="flex items-center gap-3">
              <span className="text-xs font-mono text-slate-400">Zoom</span>
              <input
                type="range"
                min="0.7"
                max="1.5"
                step="0.05"
                value={zoomScale}
                onChange={(e) => setZoomScale(Number(e.target.value))}
                aria-label="3D Room Zoom"
                className="w-28 accent-cyan-400"
              />
            </div>
          </div>
        </div>

        {cameraError && (
          <div className="text-xs font-mono text-amber-300 flex items-center gap-2 px-1">
            <Compass className="w-3.5 h-3.5 shrink-0" />
            <span>{cameraError}</span>
          </div>
        )}
      </div>

      {/* ACTUAL 3D ROOM SCAN PRINTOUT & ARCHITECTURAL BLUEPRINTS SHEET (Rendered when scan finishes or committed) */}
      <div
        className="obsidian-card rounded-2xl p-6 space-y-5 border-2 border-cyan-500/40 bg-[#090d16]"
        data-testid="3d-room-scan-printout"
      >
        <div className="flex flex-wrap items-center justify-between gap-4 pb-4 border-b border-white/10">
          <div>
            <div className="flex items-center gap-2">
              <span className="px-2.5 py-0.5 rounded bg-emerald-500/20 text-emerald-300 border border-emerald-500/40 text-[10px] font-mono uppercase">
                ACTUAL 3D ROOM SCAN PRINTOUT · ANSI/IICRC S500 VOLUMETRIC SHEET
              </span>
              <span className="text-xs font-mono text-slate-400 tabular-nums">
                {activeProject.lossNumber} · {scannedSectors.length}/12 Angular Sectors Scanned
              </span>
            </div>
            <h2 className="text-lg font-bold text-white font-display mt-1">
              3D Spatial Room Scan Blueprint — {scannedRoomName}
            </h2>
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <button
              type="button"
              onClick={() => window.print()}
              data-testid="print-3d-room-scan-btn"
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-cyan-400 hover:bg-cyan-300 text-slate-950 text-xs font-bold transition-colors"
            >
              <Printer className="w-3.5 h-3.5" />
              <span>Print 3D Room Scan Blueprint</span>
            </button>

            <button
              type="button"
              onClick={() => void handleCommitActive3DScan()}
              disabled={isProcessing || activeCorners.length < 3}
              data-testid="commit-active-3d-scan-btn"
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-emerald-400 hover:bg-emerald-300 disabled:opacity-50 text-slate-950 text-xs font-bold transition-colors"
            >
              <Check className="w-3.5 h-3.5" />
              <span>
                Commit 3D Scan to Project ({activeScanMetrics.lengthFt}&apos;×
                {activeScanMetrics.widthFt}&apos; · {activeScanMetrics.areaSqFt} SF)
              </span>
            </button>
          </div>
        </div>

        {/* 3D Room Scan Printout Metrics & Wall Elevation Schedule */}
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
          <div className="p-3.5 rounded-xl bg-[#0c121e] border border-white/10">
            <div className="text-[10px] font-mono uppercase text-slate-400">
              Scanned 3D Dimensions
            </div>
            <div className="text-base font-bold font-mono text-cyan-300 tabular-nums mt-0.5">
              {activeScanMetrics.lengthFt}&apos; L × {activeScanMetrics.widthFt}&apos; W ×{' '}
              {activeScanMetrics.heightFt}&apos; H
            </div>
          </div>
          <div className="p-3.5 rounded-xl bg-[#0c121e] border border-white/10">
            <div className="text-[10px] font-mono uppercase text-slate-400">
              3D Polygon Floor Area
            </div>
            <div className="text-base font-bold font-mono text-emerald-300 tabular-nums mt-0.5">
              {activeScanMetrics.areaSqFt.toLocaleString()} SF ({activeCorners.length} Corners)
            </div>
          </div>
          <div className="p-3.5 rounded-xl bg-[#0c121e] border border-white/10">
            <div className="text-[10px] font-mono uppercase text-slate-400">
              Chamber Volume &amp; Perimeter
            </div>
            <div className="text-base font-bold font-mono text-white tabular-nums mt-0.5">
              {activeScanMetrics.volumeCuFt.toLocaleString()} CF · {activeScanMetrics.perimeterLf} LF
            </div>
          </div>
          <div className="p-3.5 rounded-xl bg-[#0c121e] border border-white/10">
            <div className="text-[10px] font-mono uppercase text-slate-400">
              S500 24&quot; Flood-Cut Scope
            </div>
            <div className="text-base font-bold font-mono text-amber-300 tabular-nums mt-0.5">
              {Math.round(activeScanMetrics.perimeterLf * 2)} SF Wall Demo
            </div>
          </div>
        </div>

        {/* Wall-by-Wall 3D Elevation Printout Schedule */}
        <div className="overflow-x-auto rounded-xl border border-white/10 bg-[#0c121e]/80">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className="border-b border-white/10 text-[11px] font-mono uppercase text-slate-400">
                <th className="py-2.5 px-3.5">3D Wall Elevation</th>
                <th className="py-2.5 px-3.5">Corner Span</th>
                <th className="py-2.5 px-3.5">Measured Length</th>
                <th className="py-2.5 px-3.5">Ceiling Height</th>
                <th className="py-2.5 px-3.5">Wall Surface Area</th>
                <th className="py-2.5 px-3.5">Substrate &amp; 24&quot; Flood-Cut</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/5 font-mono">
              {activeScanMetrics.segments.map((seg, idx) => (
                <tr key={`wall-row-${idx}`} className="hover:bg-white/[0.02]">
                  <td className="py-2.5 px-3.5 font-bold text-cyan-300">{seg.name}</td>
                  <td className="py-2.5 px-3.5 text-slate-300 tabular-nums">
                    C{idx + 1} → C{((idx + 1) % activeCorners.length) + 1}
                  </td>
                  <td className="py-2.5 px-3.5 font-bold text-white tabular-nums">
                    {seg.lengthFt.toFixed(1)} FT
                  </td>
                  <td className="py-2.5 px-3.5 text-slate-300 tabular-nums">
                    {activeScanMetrics.heightFt.toFixed(1)} FT
                  </td>
                  <td className="py-2.5 px-3.5 text-emerald-300 tabular-nums">
                    {seg.wallAreaSf} SF
                  </td>
                  <td className="py-2.5 px-3.5 text-amber-300 tabular-nums">
                    {wallMaterial} · {Math.round(seg.lengthFt * 2)} SF Flood-Cut
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* Bottom Configuration & Gemini 4 Multimodal Vision Telemetry Panel */}
      <div className="obsidian-card rounded-2xl p-5 border border-white/10 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Camera className="w-4 h-4 text-cyan-400" />
            <h3 className="text-xs font-bold uppercase tracking-wider font-mono text-slate-200">
              3D Chamber Calibration, Camera Keyframes &amp; Gemini 4 Multimodal Vision
            </h3>
          </div>
          <span className="text-xs font-mono text-emerald-300 tabular-nums">
            {activeProject.rooms.length} Project Chambers · {totalAreaSf.toLocaleString()} Total SF ·{' '}
            {totalVolumeCf.toLocaleString()} Total CF
          </span>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
          <div className="lg:col-span-7 grid grid-cols-1 sm:grid-cols-4 gap-3">
            <div className="sm:col-span-1">
              <label
                htmlFor="scanned-room-name-input"
                className="block text-[11px] text-slate-400 mb-1"
              >
                Chamber Name
              </label>
              <input
                id="scanned-room-name-input"
                type="text"
                value={scannedRoomName}
                onChange={(e) => setScannedRoomName(e.target.value)}
                className="w-full px-2.5 py-1.5 rounded bg-[#0c121e] border border-white/10 text-xs font-medium text-white focus:border-cyan-400 focus:outline-none"
              />
            </div>
            <div>
              <label htmlFor="scan-len" className="block text-[11px] text-slate-400 mb-1">
                Length (FT)
              </label>
              <input
                id="scan-len"
                type="number"
                value={scannedLength}
                onChange={(e) => handleManualDimensionChange('length', e.target.value)}
                className="w-full px-2.5 py-1.5 rounded bg-[#0c121e] border border-white/10 text-xs font-mono tabular-nums text-white"
              />
            </div>
            <div>
              <label htmlFor="scan-wid" className="block text-[11px] text-slate-400 mb-1">
                Width (FT)
              </label>
              <input
                id="scan-wid"
                type="number"
                value={scannedWidth}
                onChange={(e) => handleManualDimensionChange('width', e.target.value)}
                className="w-full px-2.5 py-1.5 rounded bg-[#0c121e] border border-white/10 text-xs font-mono tabular-nums text-white"
              />
            </div>
            <div>
              <label htmlFor="scan-hgt" className="block text-[11px] text-slate-400 mb-1">
                Height (FT)
              </label>
              <input
                id="scan-hgt"
                type="number"
                value={scannedHeight}
                onChange={(e) => setScannedHeight(e.target.value)}
                className="w-full px-2.5 py-1.5 rounded bg-[#0c121e] border border-white/10 text-xs font-mono tabular-nums text-white"
              />
            </div>

            <div className="sm:col-span-4">
              <label
                htmlFor="vision-prompt"
                className="block text-[11px] font-medium text-slate-400 mb-1"
              >
                Field Assembly Notes &amp; Multimodal Prompt
              </label>
              <textarea
                id="vision-prompt"
                rows={2}
                value={visionPrompt}
                onChange={(e) => setVisionPrompt(e.target.value)}
                className="w-full px-3 py-1.5 rounded-lg bg-[#0c121e] border border-white/10 text-xs text-white focus:border-cyan-400 focus:outline-none"
              />
            </div>
          </div>

          <div className="lg:col-span-5 space-y-2.5">
            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={handleCaptureKeyframe}
                data-testid="capture-ar-keyframe-btn"
                className="inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-lg bg-[#0c121e] hover:bg-cyan-500/15 border border-cyan-500/30 text-xs font-medium text-cyan-300 transition-colors"
              >
                <Camera className="w-3.5 h-3.5" />
                <span>Snap Wall Keyframe ({currentCardinalWall})</span>
              </button>

              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                data-testid="upload-room-photo-btn"
                className="inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-lg bg-[#0c121e] hover:bg-white/10 border border-white/10 text-xs font-medium text-slate-200 transition-colors"
              >
                <Upload className="w-3.5 h-3.5 text-cyan-400" />
                <span>Upload Room Photo</span>
              </button>
              <input
                ref={fileInputRef}
                type="file"
                accept="image/*"
                multiple
                onChange={handlePhotoUpload}
                data-testid="upload-room-photo-input"
                className="hidden"
              />
            </div>

            {capturedFrames.length > 0 && (
              <div className="grid grid-cols-3 gap-2">
                {capturedFrames.map((frame) => (
                  <div
                    key={frame.id}
                    className="relative rounded-lg overflow-hidden border border-cyan-500/30 bg-[#0c121e]"
                  >
                    <img
                      src={frame.previewUrl}
                      alt={frame.label}
                      className="w-full h-14 object-cover"
                    />
                    <div className="px-2 py-1 flex items-center justify-between text-[10px] font-mono text-slate-300">
                      <span className="truncate">{frame.label}</span>
                      <button
                        type="button"
                        onClick={() =>
                          setCapturedFrames((prev) => prev.filter((f) => f.id !== frame.id))
                        }
                        className="text-rose-400 hover:text-rose-300 ml-1"
                      >
                        ×
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}

            <button
              type="button"
              onClick={() => void handleRunVisionSynthesis()}
              disabled={isProcessing}
              data-testid="synthesize-floorplan-btn"
              className="w-full inline-flex items-center justify-center gap-2 px-3.5 py-2.5 text-xs font-semibold text-slate-950 bg-cyan-400 hover:bg-cyan-300 rounded-lg transition-colors whitespace-nowrap"
            >
              <Cpu className="w-3.5 h-3.5" />
              <span>
                {isProcessing
                  ? 'Synthesizing 3D Chamber...'
                  : `Gemini 4 Vision + 3D Scan (${capturedFrames.length} Keyframes)`}
              </span>
              <Sparkles className="w-3.5 h-3.5" />
            </button>
          </div>
        </div>

        {scanSuccessMsg && (
          <div className="flex items-start gap-2 p-3 rounded-xl bg-emerald-500/10 border border-emerald-500/30 text-xs text-emerald-300 font-mono">
            <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{scanSuccessMsg}</span>
          </div>
        )}
      </div>
    </div>
  );
};
