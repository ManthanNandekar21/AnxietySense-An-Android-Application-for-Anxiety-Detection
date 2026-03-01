# AnxietySense

![System Overview](assets/system_architecture.png)

AnxietySense is an Android-based, non-invasive anxiety detection system 
that uses smartphone camera-based Photoplethysmography (PPG) and 
Heart Rate Variability (HRV) analysis to estimate autonomic stress levels.

The system works completely offline using only the smartphone's 
rear camera and LED flash — no external sensors required.

---

## 📱 Project Overview

AnxietySense captures fingertip PPG signals using the smartphone camera, 
processes the signal on-device, extracts HRV features, and classifies 
anxiety levels using a rule-based decision framework.

The goal is to provide a low-cost, accessible, and privacy-friendly 
solution for preliminary anxiety monitoring.

---

## 🔬 System Methodology

### 1️⃣ PPG Signal Acquisition
- Fingertip placed over rear camera and LED flash
- 30-second recording at 30 FPS
- Red channel intensity extracted frame-by-frame
- Blood Volume Pulse (BVP) signal generated

### 2️⃣ Signal Preprocessing
- Butterworth bandpass filter (0.7 Hz – 4 Hz)
- Removes motion artifacts, baseline drift, and noise
- Produces clean PPG waveform

### 3️⃣ Peak Detection & IBI Extraction
- Systolic peaks detected from filtered PPG
- Physiological constraints applied (max 240 BPM)
- Inter-Beat Intervals (IBIs) computed:
  
  IBI(i) = t(i+1) – t(i)

- IBIs outside 300–2000 ms removed

### 4️⃣ Heart Rate Estimation

HR = 60 / RR_mean

Where RR_mean is the average inter-beat interval.

---

## 📊 HRV Feature Extraction

### Time-Domain Features (Supportive)
- RMSSD (parasympathetic activity indicator)
- SDNN (overall autonomic flexibility)

These features are used for physiological interpretation.

### Frequency-Domain Features (Primary Decision Metric)

Power Spectral Density (PSD) computed to obtain:

- LF (0.04–0.15 Hz)
- HF (0.15–0.40 Hz)

LF/HF ratio calculated:

LF/HF = PLF / PHF

This ratio reflects sympathetic-parasympathetic balance.

---

## 🧠 Anxiety Classification Criteria

- LF/HF < 1.0 → Relaxed
- 1.0 ≤ LF/HF ≤ 2.5 → Mild Stress
- LF/HF > 2.5 → High Probability of Anxiety

The LF/HF ratio is selected as the primary indicator due to its direct 
relationship with autonomic nervous system balance.

---

## 📈 Validation Results

Heart rate measurements were compared against a medical-grade pulse oximeter.

Observed variation:
- 0.00% – 5.49%

This demonstrates acceptable accuracy under controlled conditions.

---

## 🛠 Tech Stack

- Android Studio (Kotlin)
- Python (Signal Processing)
- Chaquopy (Python integration)
- NumPy
- SciPy
- Butterworth Filtering
- Peak Detection Algorithm
- HRV Spectral Analysis

---

## 🔒 Privacy & Design Philosophy

- Fully offline processing
- No cloud dependency
- No wearable devices required
- Uses only built-in smartphone hardware

---

## ⚠ Disclaimer

This application is intended for preliminary monitoring and educational purposes.
It is not a medical diagnostic tool and should not replace professional healthcare advice.