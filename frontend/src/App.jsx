import React, { useState, useRef, useEffect } from 'react';

// Sample JDs for easy click-and-test experience
const SAMPLE_JDS = [
  {
    title: "Senior Java & Databases Engineer",
    text: "We are looking for a Senior Java Developer with 5+ years of experience. The candidate should have deep knowledge of Java Core, JVM Memory Management, and Garbage Collection. Strong SQL optimization skills, index structures (B-Trees), and database transaction isolation levels are required. Experience in microservices, Spring Boot, and transaction management (@Transactional) is highly preferred."
  },
  {
    title: "Spring Boot Microservices Specialist",
    text: "Join our team to build high-scale cloud platforms! The ideal developer will be an expert in Spring Boot, Spring Bean lifecycle, Dependency Injection, and Spring Transaction propagation. You will design distributed systems using Caching Strategies (Cache-Aside, Write-Back) and coordinate event-driven services using Apache Kafka or RabbitMQ. Knowledge of distributed consistency patterns (Saga, Outbox) is essential."
  },
  {
    title: "Fullstack Platform Developer",
    text: "Seeking a fullstack developer proficient in Java Spring Boot backend APIs and React frontend interfaces. Must understand JPA, SQL query optimization, and REST API design. Familiarity with system scalability, load balancing, caching, and fundamental data structures is desired. Ability to write clean, modular, and well-tested code is a must."
  }
];

function App() {
  // Navigation & Core States
  // screen can be: 'upload' | 'selection' | 'qa' | 'interview' | 'feedback'
  const [screen, setScreen] = useState('upload');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const title = "devPrep{ }";

  // Upload Screen State
  const [jdText, setJdText] = useState('');
  const [extractedSkills, setExtractedSkills] = useState([]);
  const [selectedSkills, setSelectedSkills] = useState([]);

  // Mode 1: Q&A study guide state
  const [studyGuideQuestions, setStudyGuideQuestions] = useState([]);
  const [expandedQaIndex, setExpandedQaIndex] = useState(null);
  const [copiedIndex, setCopiedIndex] = useState(null);

  // Interview Screen State (Mode 2)
  const [sessionId, setSessionId] = useState('');
  const [currentQuestion, setCurrentQuestion] = useState('');
  const [currentQuestionIndex, setCurrentQuestionIndex] = useState(0);
  const [totalQuestions, setTotalQuestions] = useState(5);
  const [chatHistory, setChatHistory] = useState([]);
  const [answerText, setAnswerText] = useState('');
  const [submittingAnswer, setSubmittingAnswer] = useState(false);
  const [evaluationInProgress, setEvaluationInProgress] = useState(false);

  // Voice Input States (Speech to Text)
  const [isListening, setIsListening] = useState(false);
  const [speechSupported, setSpeechSupported] = useState(true);
  const recognitionRef = useRef(null);

  // Feedback Screen State
  const [feedbackReport, setFeedbackReport] = useState(null);

  // Rotating roles state
  const [roleIndex, setRoleIndex] = useState(0);
  const ROLES = ["Senior Engineer", "System Architect", "Principal Engineer", "Lead Developer", "Engineering Manager"];

  const chatEndRef = useRef(null);
  const textareaRef = useRef(null);

  // Auto-scroll chat to bottom
  useEffect(() => {
    if (chatEndRef.current) {
      chatEndRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [chatHistory, loading, evaluationInProgress]);

  // Check Speech Recognition Support
  useEffect(() => {
    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      setSpeechSupported(false);
    }
  }, []);

  // Handle textarea height auto-expansion
  useEffect(() => {
    if (textareaRef.current) {
      textareaRef.current.style.height = 'auto';
      textareaRef.current.style.height = `${Math.min(textareaRef.current.scrollHeight, 200)}px`;
    }
  }, [answerText, screen]);

  // Rotating roles timer on landing page
  useEffect(() => {
    if (screen === 'upload') {
      const interval = setInterval(() => {
        setRoleIndex(prev => (prev + 1) % ROLES.length);
      }, 2500);
      return () => clearInterval(interval);
    }
  }, [screen]);

  const selectSampleJd = (sample) => {
    setJdText(sample.text);
  };

  const handleUploadJd = async () => {
    if (!jdText.trim()) {
      setError('Please paste a job description or select a sample first.');
      return;
    }
    setLoading(true);
    setError('');
    try {
      const res = await fetch('http://localhost:8080/api/jd/upload', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text: jdText })
      });
      if (!res.ok) throw new Error('Failed to parse JD. Ensure backend is running.');
      const data = await res.json();
      setExtractedSkills(data.skills);
      setSelectedSkills(data.skills); // select all by default
      setScreen('selection'); // Move to selection page
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  const toggleSkillSelection = (skill) => {
    if (selectedSkills.includes(skill)) {
      setSelectedSkills(selectedSkills.filter(s => s !== skill));
    } else {
      setSelectedSkills([...selectedSkills, skill]);
    }
  };

  // MODE 1: Generate study guide questions
  const handleGenerateQuestionsMode = async () => {
    if (selectedSkills.length === 0) {
      setError('Please select at least one skill to generate questions.');
      return;
    }
    setLoading(true);
    setError('');
    try {
      const res = await fetch('http://localhost:8080/api/questions/generate', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ skills: selectedSkills })
      });
      if (!res.ok) throw new Error('Failed to generate study guide questions.');
      const data = await res.json();
      setStudyGuideQuestions(data);
      setScreen('qa');
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  // MODE 2: Start Mock Interview
  const handleStartInterviewMode = async () => {
    if (selectedSkills.length === 0) {
      setError('Please select at least one skill to start the interview.');
      return;
    }
    setLoading(true);
    setError('');
    try {
      const res = await fetch('http://localhost:8080/api/interview/start', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ skills: selectedSkills })
      });
      if (!res.ok) throw new Error('Failed to start interview.');
      const data = await res.json();
      setSessionId(data.sessionId);
      setCurrentQuestion(data.firstQuestion);
      setCurrentQuestionIndex(0);
      setTotalQuestions(5);

      // Initialize Chat History
      setChatHistory([
        {
          id: 'system-welcome',
          sender: 'ai',
          text: `Welcome! Based on your selected skills (${selectedSkills.join(', ')}), I have generated 5 technical questions starting from foundational concepts to advanced systems. Let's begin.`,
          type: 'text'
        },
        {
          id: 'q-0',
          sender: 'ai',
          text: data.firstQuestion,
          type: 'text'
        }
      ]);
      setScreen('interview');
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  const handleSpeechToggle = () => {
    if (!speechSupported) {
      alert("Voice input is not supported in this browser. Please use Chrome or Edge.");
      return;
    }

    if (isListening) {
      if (recognitionRef.current) {
        recognitionRef.current.stop();
      }
      setIsListening(false);
    } else {
      const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
      const rec = new SpeechRecognition();
      rec.continuous = false; // captures short answers cleanly
      rec.interimResults = false;
      rec.lang = 'en-US';

      rec.onstart = () => {
        setIsListening(true);
      };

      rec.onend = () => {
        setIsListening(false);
      };

      rec.onerror = (e) => {
        console.error("Speech Recognition Error:", e.error);
        setIsListening(false);
      };

      rec.onresult = (event) => {
        const transcript = event.results[0][0].transcript;
        setAnswerText(prev => prev + (prev.endsWith(' ') || prev === '' ? '' : ' ') + transcript);
      };

      recognitionRef.current = rec;
      rec.start();
    }
  };

  const handleSubmitAnswer = async () => {
    if (!answerText.trim() || submittingAnswer) return;

    // Stop listening if voice input is active
    if (isListening && recognitionRef.current) {
      recognitionRef.current.stop();
      setIsListening(false);
    }

    const answer = answerText.trim();
    setAnswerText('');
    setSubmittingAnswer(true);
    setEvaluationInProgress(true);

    // 1. Add User Answer to Chat
    const userMsgId = `user-a-${currentQuestionIndex}`;
    setChatHistory(prev => [
      ...prev,
      {
        id: userMsgId,
        sender: 'user',
        text: answer,
        type: 'text',
        timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
      }
    ]);

    try {
      // 2. Submit to Backend for Evaluation
      const res = await fetch('http://localhost:8080/api/interview/answer', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sessionId, answer })
      });
      if (!res.ok) throw new Error('Network error during evaluation.');
      const evalData = await res.json();

      // 3. Add Inline Evaluation Card in Chat
      setChatHistory(prev => [
        ...prev,
        {
          id: `eval-${currentQuestionIndex}`,
          sender: 'ai',
          type: 'evaluation',
          evaluation: evalData
        }
      ]);

      setEvaluationInProgress(false);

      // 4. Handle Next Question
      if (evalData.nextQuestion) {
        setTimeout(() => {
          setChatHistory(prev => [
            ...prev,
            {
              id: `q-${currentQuestionIndex + 1}`,
              sender: 'ai',
              text: evalData.nextQuestion,
              type: 'text'
            }
          ]);
          setCurrentQuestion(evalData.nextQuestion);
          setCurrentQuestionIndex(prev => prev + 1);
        }, 1500); // slight pause to let candidate digest feedback
      } else {
        // Mock Interview Finished!
        setCurrentQuestionIndex(5);
        setChatHistory(prev => [
          ...prev,
          {
            id: 'system-finish',
            sender: 'ai',
            text: "Congratulations! You have completed all mock interview questions. Click below to compile your feedback report and study plan.",
            type: 'text',
            isFinishMessage: true
          }
        ]);
      }
    } catch (e) {
      setChatHistory(prev => [
        ...prev,
        {
          id: `error-${Date.now()}`,
          sender: 'ai',
          text: `Sorry, there was an issue evaluating your answer: ${e.message}. Please try resubmitting.`,
          type: 'text'
        }
      ]);
      setEvaluationInProgress(false);
    } finally {
      setSubmittingAnswer(false);
    }
  };

  const handleFinishInterview = async () => {
    setLoading(true);
    try {
      const res = await fetch(`http://localhost:8080/api/interview/feedback?sessionId=${sessionId}`);
      if (!res.ok) throw new Error('Failed to retrieve feedback report.');
      const data = await res.json();
      setFeedbackReport(data);
      setScreen('feedback');
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  const copyToClipboard = (text, index) => {
    navigator.clipboard.writeText(text);
    setCopiedIndex(index);
    setTimeout(() => setCopiedIndex(null), 2000);
  };

  const handleRestart = () => {
    setJdText('');
    setExtractedSkills([]);
    setSelectedSkills([]);
    setSessionId('');
    setCurrentQuestion('');
    setCurrentQuestionIndex(0);
    setChatHistory([]);
    setAnswerText('');
    setFeedbackReport(null);
    setError('');
    setScreen('upload');
  };

  const handleBackToSelection = () => {
    setError('');
    setScreen('selection');
  };

  return (
    <div className={`app-container ${screen === 'interview' ? 'screen-interview' : ''}`}>
      {/* Header */}
      <header className="app-header">
        <div style={{ display: 'flex', alignItems: 'center', gap: '20px' }}>
          <a href="#" className="logo" onClick={handleRestart} style={{ display: 'flex', alignItems: 'baseline' }}>
            <span className="logo-stylish">{title}</span><span className="logo-dot"></span>
          </a>
          {screen !== 'upload' && (
            <button className="btn" style={{ padding: '4px 12px', fontSize: '12px', background: 'var(--color-bone)' }} onClick={handleRestart}>
              ← Restart Setup
            </button>
          )}
        </div>
        <div style={{ fontSize: '13px', color: 'var(--color-slate)', fontWeight: 500 }}>
          {screen === 'upload' && `Setup: Ingest Job Description`}
          {screen === 'selection' && `Setup: Choose Preparation Mode`}
          {screen === 'qa' && `Mode 1: Generated Study Guide`}
          {screen === 'interview' && `Mode 2: Live Mock Interview`}
          {screen === 'feedback' && `Mode 2: Evaluation Report`}
        </div>
      </header>

      {/* Screen 1: Upload Job Description */}
      {screen === 'upload' && (
        <div>
          <div style={{ display: 'flex', justifyContent: 'center', marginBottom: '16px' }}>
            <span className="badge-promo">✨ Powered by GitHub Models & RAG</span>
          </div>
          <h1 className="display-hero">
            Prepare Like a <span key={roleIndex} className="role-animation">{ROLES[roleIndex]}</span>
          </h1>
          <p className="subtitle">
            Upload any job description. Our system extracts core technical topics, retrieves custom references, and prepares custom study guides or interactive mock sessions.
          </p>

          {/* Core Technical Topics Ticker */}
          <div style={{ display: 'flex', justifyContent: 'center', flexWrap: 'wrap', gap: '10px', marginBottom: '40px', maxWidth: '800px', marginLeft: 'auto', marginRight: 'auto' }}>
            <span className="tag-pill" style={{ background: 'var(--color-bone)', fontSize: '12.5px' }}>☕ JVM Memory & GC</span>
            <span className="tag-pill" style={{ background: 'var(--color-bone)', fontSize: '12.5px' }}>⚡ Concurrency & JMM</span>
            <span className="tag-pill" style={{ background: 'var(--color-bone)', fontSize: '12.5px' }}>🌱 Bean Lifecycles</span>
            <span className="tag-pill" style={{ background: 'var(--color-bone)', fontSize: '12.5px' }}>💾 Transaction propagation</span>
            <span className="tag-pill" style={{ background: 'var(--color-bone)', fontSize: '12.5px' }}>📊 B-Tree Indexing</span>
            <span className="tag-pill" style={{ background: 'var(--color-bone)', fontSize: '12.5px' }}>🔒 ACID isolation levels</span>
            <span className="tag-pill" style={{ background: 'var(--color-bone)', fontSize: '12.5px' }}>⚡ Caching strategies</span>
            <span className="tag-pill" style={{ background: 'var(--color-bone)', fontSize: '12.5px' }}>📡 Saga & Outbox patterns</span>
          </div>

          <div className="grid-2">
            {/* Input Side */}
            <div className="card">
              <h2 className="serif-title" style={{ fontSize: '22px', marginBottom: '16px' }}>Input Job Description</h2>
              <textarea
                className="jd-textarea"
                placeholder="Paste the target job description here..."
                value={jdText}
                onChange={(e) => setJdText(e.target.value)}
              />
              {error && <p style={{ color: 'red', fontSize: '14px', marginTop: '8px' }}>{error}</p>}

              <div style={{ marginTop: '16px', display: 'flex', gap: '12px' }}>
                <button className="btn btn-secondary" onClick={handleUploadJd} disabled={loading}>
                  {loading ? 'Analyzing JD & Loading Embeddings...' : 'Extract Required Skills'}
                </button>
              </div>

              {/* Sample Selector */}
              <div style={{ marginTop: '24px' }}>
                <p style={{ fontSize: '13px', fontWeight: 600, color: 'var(--color-slate)', marginBottom: '8px' }}>Or test quickly with a template:</p>
                <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                  {SAMPLE_JDS.map((sample, idx) => (
                    <button
                      key={idx}
                      className="btn"
                      style={{
                        justifyContent: 'flex-start',
                        textAlign: 'left',
                        background: 'var(--color-bone)',
                        fontSize: '13px',
                        padding: '10px 16px',
                        border: '1px solid var(--color-silver)'
                      }}
                      onClick={() => selectSampleJd(sample)}
                    >
                      {sample.title}
                    </button>
                  ))}
                </div>
              </div>
            </div>

            {/* Dynamic Step-by-Step Flow Graphic Card */}
            <div className="card" style={{ display: 'flex', flexDirection: 'column', justifyContent: 'center', backgroundColor: 'var(--color-bone)', border: 'none' }}>
              <h2 className="serif-title" style={{ fontSize: '26px', marginBottom: '16px', color: 'var(--color-obsidian)' }}>How devPrep() Works</h2>
              <div className="timeline">
                <div className="timeline-item">
                  <div className="timeline-number">1</div>
                  <div className="timeline-content">
                    <h4>Ingest Job Description</h4>
                    <p>Parse technical requirements, languages, frameworks, and architectures.</p>
                  </div>
                </div>
                <div className="timeline-item">
                  <div className="timeline-number">2</div>
                  <div className="timeline-content">
                    <h4>RAG Knowledge Mapping</h4>
                    <p>Retrieve concept references matching requirements using semantic embeddings.</p>
                  </div>
                </div>
                <div className="timeline-item">
                  <div className="timeline-number">3</div>
                  <div className="timeline-content">
                    <h4>Dual Preparation Modes</h4>
                    <p>Study structured Q&As or run mock sessions with dynamic speech-to-text inputs.</p>
                  </div>
                </div>
                <div className="timeline-item">
                  <div className="timeline-number">4</div>
                  <div className="timeline-content">
                    <h4>Granular AI Evaluation</h4>
                    <p>Review overall scores, marked missing concepts, and step-by-step improvements.</p>
                  </div>
                </div>
              </div>
            </div>
          </div>

          {/* Stat Metric Cards Grid */}
          <div className="stat-grid">
            <div className="stat-card">
              <div className="stat-number">10+</div>
              <div className="stat-label">Core Technical Topics</div>
            </div>
            <div className="stat-card">
              <div className="stat-number">Real-time</div>
              <div className="stat-label">Speech-To-Text Input</div>
            </div>
            <div className="stat-card">
              <div className="stat-number">100% Free</div>
              <div className="stat-label">GitHub Models Powered</div>
            </div>
            <div className="stat-card">
              <div className="stat-number">Instant</div>
              <div className="stat-label">Inline AI Grading</div>
            </div>
          </div>
        </div>
      )}

      {/* Screen 2: Mode Selection */}
      {screen === 'selection' && (
        <div style={{ maxWidth: '850px', margin: '0 auto', width: '100%' }}>
          <h1 className="display-hero">Review Skills & Choose Mode</h1>
          <p className="subtitle">
            Confirm technical skills extracted from the job description, then choose how you want to prepare.
          </p>

          {/* Skill Tag Panel */}
          <div className="card" style={{ marginBottom: '32px' }}>
            <h3 className="serif-title" style={{ fontSize: '20px', marginBottom: '12px' }}>Skill Mapping</h3>
            <p style={{ fontSize: '14px', color: 'var(--color-slate)', marginBottom: '16px' }}>
              Click tag pills to toggle whether they are included in the generated materials:
            </p>
            <div className="tags-container">
              {extractedSkills.map((skill, idx) => {
                const isSelected = selectedSkills.includes(skill);
                return (
                  <button
                    key={idx}
                    onClick={() => toggleSkillSelection(skill)}
                    className="tag-pill"
                    style={{
                      backgroundColor: isSelected ? 'var(--color-lilac-bloom)' : 'var(--color-bone)',
                      borderColor: isSelected ? 'var(--color-lilac-bloom)' : 'var(--color-silver)',
                      color: 'var(--color-obsidian)',
                      cursor: 'pointer'
                    }}
                  >
                    {isSelected ? '✓ ' : ''}{skill}
                  </button>
                );
              })}
            </div>
            {selectedSkills.length === 0 && (
              <p style={{ color: 'red', fontSize: '13.5px', marginTop: '8px' }}>Please select at least one skill to proceed.</p>
            )}
          </div>

          {/* Dual Mode Options */}
          <div className="grid-2">
            {/* Mode 1 Card */}
            <div className="card" style={{ display: 'flex', flexDirection: 'column', justifyContent: 'space-between', border: '1px solid var(--color-silver)' }}>
              <div>
                <span style={{ fontSize: '11px', fontWeight: 700, textTransform: 'uppercase', tracking: '1px', color: 'var(--color-slate)', display: 'block', marginBottom: '8px' }}>Mode 1</span>
                <h2 className="serif-title" style={{ fontSize: '24px', marginBottom: '12px' }}>Q&A Study Guide</h2>
                <p style={{ fontSize: '14.5px', color: 'var(--color-slate)', marginBottom: '16px', lineHeight: 1.6 }}>
                  Generate a structured reading list of technical questions, full text answers, explanations of design trade-offs, and copyable coding examples based on target skills.
                </p>
              </div>
              <button
                className="btn btn-secondary"
                style={{ width: '100%', padding: '14px' }}
                onClick={handleGenerateQuestionsMode}
                disabled={loading || selectedSkills.length === 0}
              >
                {loading ? 'Generating Study Guide...' : 'Generate Q&A Guide'}
              </button>
            </div>

            {/* Mode 2 Card */}
            <div className="card" style={{ display: 'flex', flexDirection: 'column', justifyContent: 'space-between', background: 'var(--color-bone)', border: 'none' }}>
              <div>
                <span style={{ fontSize: '11px', fontWeight: 700, textTransform: 'uppercase', tracking: '1px', color: 'var(--color-slate)', display: 'block', marginBottom: '8px' }}>Mode 2</span>
                <h2 className="serif-title" style={{ fontSize: '24px', marginBottom: '12px' }}>Interactive Mock Interview</h2>
                <p style={{ fontSize: '14.5px', color: 'var(--color-graphite)', marginBottom: '16px', lineHeight: 1.6 }}>
                  Conduct a stateful interview simulation where a senior AI interviewer asks questions sequentially. Provide answers via typing or voice, and receive detailed grading.
                </p>
              </div>
              <button
                className="btn btn-primary"
                style={{ width: '100%', padding: '14px' }}
                onClick={handleStartInterviewMode}
                disabled={loading || selectedSkills.length === 0}
              >
                {loading ? 'Initializing Session...' : 'Start Mock Session'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Screen 3: Mode 1 Q&A Guide View */}
      {screen === 'qa' && (
        <div style={{ maxWidth: '850px', margin: '0 auto', width: '100%' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '24px' }}>
            <div>
              <h1 className="serif-title" style={{ fontSize: '32px' }}>Generated Study Guide</h1>
              <p style={{ fontSize: '14.5px', color: 'var(--color-slate)' }}>Review core concepts, detailed explanations, and optimized code templates.</p>
            </div>
            <button className="btn btn-secondary" onClick={handleBackToSelection}>
              Back to Modes
            </button>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', marginBottom: '48px' }}>
            {studyGuideQuestions.map((qa, index) => {
              const isExpanded = expandedQaIndex === index;
              return (
                <div key={index} className="card" style={{ padding: '24px' }}>
                  <div
                    style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', cursor: 'pointer' }}
                    onClick={() => setExpandedQaIndex(isExpanded ? null : index)}
                  >
                    <h3 className="serif-title" style={{ fontSize: '19px', paddingRight: '16px', color: 'var(--color-obsidian)', lineHeight: 1.4 }}>
                      Q{index + 1}: {qa.question}
                    </h3>
                    <span style={{ fontSize: '20px', color: 'var(--color-slate)', userSelect: 'none' }}>
                      {isExpanded ? '−' : '+'}
                    </span>
                  </div>

                  {isExpanded && (
                    <div style={{ marginTop: '20px', borderTop: '1px solid var(--color-bone)', paddingTop: '16px' }} className="sans-body">
                      {/* Ideal Answer Section */}
                      <div style={{ marginBottom: '16px' }}>
                        <p style={{ fontWeight: 600, fontSize: '13px', textTransform: 'uppercase', color: 'var(--color-obsidian)', marginBottom: '6px' }}>
                          Ideal Answer Response:
                        </p>
                        <p style={{ fontSize: '15px', color: 'var(--color-graphite)', lineHeight: 1.6 }}>
                          {qa.answer}
                        </p>
                      </div>

                      {/* Explanation Section */}
                      <div style={{ marginBottom: '20px' }}>
                        <p style={{ fontWeight: 600, fontSize: '13px', textTransform: 'uppercase', color: 'var(--color-slate)', marginBottom: '6px' }}>
                          Technical Explanation & Trade-offs:
                        </p>
                        <p style={{ fontSize: '14.5px', color: 'var(--color-slate)', lineHeight: 1.6, whiteSpace: 'pre-line' }}>
                          {qa.explanation}
                        </p>
                      </div>

                      {/* Code Example Section */}
                      {qa.codeExample && (
                        <div style={{ marginTop: '16px' }}>
                          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', backgroundColor: '#1e1e1e', color: '#fff', padding: '6px 16px', borderTopLeftRadius: '8px', borderTopRightRadius: '8px' }}>
                            <span style={{ fontSize: '11px', fontWeight: 600, textTransform: 'uppercase' }}>Reference Code Implementation</span>
                            <button
                              className="btn"
                              style={{ background: 'transparent', border: 'none', color: '#fff', fontSize: '11px', padding: '4px', cursor: 'pointer' }}
                              onClick={() => copyToClipboard(qa.codeExample, index)}
                            >
                              {copiedIndex === index ? '✓ Copied' : 'Copy Code'}
                            </button>
                          </div>
                          <pre style={{
                            backgroundColor: '#282828',
                            color: '#e4e4e4',
                            padding: '16px',
                            borderBottomLeftRadius: '8px',
                            borderBottomRightRadius: '8px',
                            fontSize: '13px',
                            fontFamily: 'Consolas, Monaco, monospace',
                            overflowX: 'auto',
                            margin: 0
                          }}>
                            <code>{qa.codeExample}</code>
                          </pre>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Screen 4: Stateful Mock Interview Chat */}
      {screen === 'interview' && (
        <div className="interview-layout-split">
          {/* Sidebar */}
          <aside className="sidebar">
            <div className="card" style={{ padding: '20px' }}>
              <h3 className="serif-title" style={{ fontSize: '18px', marginBottom: '12px' }}>Session Status</h3>
              <div className="progress-bar-container">
                <div
                  className="progress-bar-fill"
                  style={{ width: `${(currentQuestionIndex / totalQuestions) * 100}%` }}
                />
              </div>
              <p style={{ fontSize: '13px', fontWeight: 600 }}>
                Question {Math.min(currentQuestionIndex + 1, totalQuestions)} of {totalQuestions}
              </p>
            </div>

            <div className="card" style={{ padding: '20px' }}>
              <h3 className="serif-title" style={{ fontSize: '18px', marginBottom: '12px' }}>Topic Focus</h3>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
                {selectedSkills.map((skill, idx) => (
                  <span key={idx} className="tag-pill" style={{ fontSize: '11px', padding: '4px 8px' }}>
                    {skill}
                  </span>
                ))}
              </div>
            </div>

            {speechSupported ? (
              <div className="card" style={{ padding: '20px', backgroundColor: 'rgba(241, 204, 255, 0.15)', border: '1px solid var(--color-lilac-bloom)' }}>
                <h4 className="serif-title" style={{ fontSize: '14px', marginBottom: '6px' }}>Speech Recognition Enabled</h4>
                <p style={{ fontSize: '12px', color: 'var(--color-slate)', lineHeight: 1.5 }}>
                  Click the 🎤 button inside the input bar to speak. The system converts speech to text in real-time, letting you perform hands-free mock interviews.
                </p>
              </div>
            ) : (
              <div className="card" style={{ padding: '20px', backgroundColor: 'var(--color-bone)', border: 'none' }}>
                <h4 className="serif-title" style={{ fontSize: '14px', marginBottom: '6px', color: 'red' }}>Speech Recognition Blocked</h4>
                <p style={{ fontSize: '12px', color: 'var(--color-slate)', lineHeight: 1.5 }}>
                  Your browser does not support Speech Recognition. Use Google Chrome or Microsoft Edge for the interactive voice features.
                </p>
              </div>
            )}
          </aside>

          {/* Chat Window */}
          <main className="interview-layout">
            <div className="chat-box">
              {chatHistory.map((msg, index) => {
                if (msg.type === 'evaluation') {
                  const ev = msg.evaluation;
                  return (
                    <div key={msg.id || index} className="eval-card-chat">
                      <div style={{ display: 'flex', alignItems: 'center', marginBottom: '8px' }}>
                        <span className="score-badge">{ev.score}</span>
                        <h4 style={{ margin: 0, fontSize: '15px', fontWeight: 700 }}>Inline Grader Feedback</h4>
                      </div>
                      <p style={{ fontSize: '14px', marginBottom: '10px', color: 'var(--color-graphite)' }}>
                        <strong>Feedback:</strong> {ev.feedback}
                      </p>

                      {ev.missingTopics && ev.missingTopics.length > 0 && (
                        <div style={{ marginBottom: '8px' }}>
                          <span style={{ fontSize: '13px', fontWeight: 600, marginRight: '8px' }}>Missing Concepts:</span>
                          {ev.missingTopics.map((topic, i) => (
                            <span key={i} className="eval-concept-pill">{topic}</span>
                          ))}
                        </div>
                      )}

                      <p style={{ fontSize: '13.5px', marginBottom: '8px', color: 'var(--color-graphite)' }}>
                        <strong>Key Improvements:</strong> {ev.improvements}
                      </p>

                      <details style={{ marginTop: '8px', borderTop: '1px solid var(--color-silver)', paddingTop: '8px' }}>
                        <summary style={{ fontSize: '13px', cursor: 'pointer', fontWeight: 600, color: 'var(--color-slate)' }}>
                          View Ideal Answer Reference
                        </summary>
                        <p style={{ fontSize: '13.5px', marginTop: '6px', color: 'var(--color-slate)', whiteSpace: 'pre-line' }}>
                          {ev.correctAnswer}
                        </p>
                      </details>
                    </div>
                  );
                }

                return (
                  <div
                    key={msg.id || index}
                    className={`message-bubble ${msg.sender === 'ai' ? 'bubble-ai' : 'bubble-user'}`}
                  >
                    <div>{msg.text}</div>

                    {msg.isFinishMessage && (
                      <div style={{ marginTop: '16px' }}>
                        <button className="btn btn-primary" onClick={handleFinishInterview}>
                          Compile Report & Plan
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}

              {evaluationInProgress && (
                <div className="message-bubble bubble-ai" style={{ alignSelf: 'flex-start' }}>
                  <div style={{ fontSize: '13.5px', color: 'var(--color-slate)', marginBottom: '4px' }}>AI Grader is evaluating answer correctness & context...</div>
                  <div className="dot-loading">
                    <span></span>
                    <span></span>
                    <span></span>
                  </div>
                </div>
              )}

              <div ref={chatEndRef} />
            </div>

            {/* Input Bar */}
            {currentQuestionIndex < totalQuestions && (
              <div>
                <div className="input-container" style={{ position: 'relative' }}>
                  <textarea
                    ref={textareaRef}
                    className="answer-input"
                    rows={2}
                    placeholder={isListening ? "Listening... Speak clearly. Click the mic button to stop." : "Type your explanation here... Use details to score higher."}
                    value={answerText}
                    onChange={(e) => setAnswerText(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' && !e.shiftKey) {
                        e.preventDefault();
                        handleSubmitAnswer();
                      }
                    }}
                    style={{
                      border: isListening ? '1px solid var(--color-lilac-bloom)' : 'none',
                      backgroundColor: isListening ? 'rgba(241, 204, 255, 0.05)' : 'transparent',
                      transition: 'var(--transition-fast)'
                    }}
                    disabled={submittingAnswer || evaluationInProgress}
                  />

                  {/* Microphone Action Button */}
                  <button
                    className={`btn ${isListening ? 'btn-voice-active' : ''}`}
                    onClick={handleSpeechToggle}
                    style={{
                      padding: '8px',
                      borderRadius: '50%',
                      width: '40px',
                      height: '40px',
                      background: isListening ? '#ff4d4d' : 'var(--color-bone)',
                      color: isListening ? '#fff' : 'var(--color-obsidian)',
                      border: '1px solid var(--color-silver)',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      cursor: 'pointer',
                      boxShadow: isListening ? '0 0 12px #ff4d4d' : 'none',
                      transition: 'var(--transition-fast)'
                    }}
                    title={isListening ? "Stop voice transcription" : "Trigger Speech-to-Text Input"}
                    disabled={submittingAnswer || evaluationInProgress}
                  >
                    🎤
                  </button>

                  <button
                    className="btn btn-secondary"
                    style={{ padding: '10px 20px', borderRadius: '8px', height: '40px', marginLeft: '8px' }}
                    onClick={handleSubmitAnswer}
                    disabled={!answerText.trim() || submittingAnswer || evaluationInProgress}
                  >
                    Send
                  </button>
                </div>
                {isListening && (
                  <div style={{ fontSize: '11px', color: 'var(--color-slate)', marginTop: '4px', display: 'flex', alignItems: 'center', gap: '6px', animation: 'fadeIn 0.5s infinite alternate' }}>
                    <span style={{ width: '6px', height: '6px', background: '#ff4d4d', borderRadius: '50%' }}></span>
                    Microphone is recording... Speak your answer now.
                  </div>
                )}
              </div>
            )}
          </main>
        </div>
      )}

      {/* Screen 5: Cumulative Feedback Report */}
      {screen === 'feedback' && feedbackReport && (
        <div style={{ maxWidth: '850px', margin: '0 auto', width: '100%' }}>
          <div className="feedback-summary-header">
            <h1 className="display-hero">Your Interview Report</h1>
            <div className="score-hero">
              {feedbackReport.overallScore.toFixed(1)}<span>/10</span>
            </div>
            <p className="score-desc">Overall Score based on correctness and conceptual depth</p>
          </div>

          <div className="grid-2" style={{ marginBottom: '32px' }}>
            {/* Weak Areas Card */}
            <div className="card weak-areas-card">
              <h2 className="serif-title" style={{ fontSize: '22px', marginBottom: '12px' }}>Core Weak Concepts</h2>
              {feedbackReport.weakTopics.length === 0 ? (
                <p style={{ fontSize: '15px' }}>Incredible! You didn't demonstrate any significant conceptual gaps.</p>
              ) : (
                <div>
                  <p style={{ fontSize: '14px', marginBottom: '12px' }}>Our RAG grader identified low-scoring patterns on the following topics:</p>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px' }}>
                    {feedbackReport.weakTopics.map((topic, i) => (
                      <span key={i} className="tag-pill" style={{ background: 'var(--color-obsidian)', color: 'var(--color-paper)', borderColor: 'var(--color-obsidian)' }}>
                        {topic}
                      </span>
                    ))}
                  </div>
                </div>
              )}
            </div>

            {/* Study Plan Outline */}
            <div className="card" style={{ backgroundColor: 'var(--color-bone)', borderColor: 'transparent' }}>
              <h2 className="serif-title" style={{ fontSize: '22px', marginBottom: '12px' }}>Study Guidelines</h2>
              <p style={{ fontSize: '14.5px', color: 'var(--color-slate)' }}>
                Focus your preparation on building concrete definitions. Use bulleted summaries and explain dynamic mechanics (such as GC phases, proxy mechanics, or transactions) sequentially to achieve senior-level depth.
              </p>
            </div>
          </div>

          {/* Action Plan */}
          <div className="report-section card" style={{ marginBottom: '32px' }}>
            <h2 className="serif-title report-section-title">Personalized Preparation Plan</h2>
            <div style={{ fontSize: '15px', lineHeight: 1.7, whiteSpace: 'pre-line' }} className="sans-body">
              {feedbackReport.personalizedPlan}
            </div>
          </div>

          {/* Detailed Question Review */}
          <div className="report-section">
            <h2 className="serif-title report-section-title">Detailed Question Review</h2>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '24px' }}>
              {feedbackReport.evaluations.map((evalItem, index) => (
                <div key={index} className="card">
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '12px' }}>
                    <h3 className="serif-title" style={{ fontSize: '18px' }}>
                      Question {index + 1}
                    </h3>
                    <span className="score-badge" style={{ margin: 0 }}>{evalItem.score}</span>
                  </div>
                  <p style={{ fontSize: '15px', fontWeight: 600, marginBottom: '8px', color: 'var(--color-obsidian)' }}>
                    Q: {evalItem.question}
                  </p>
                  <div style={{ background: 'var(--color-bone)', padding: '12px', borderRadius: '8px', marginBottom: '12px', fontSize: '14px' }}>
                    <p style={{ fontWeight: 600, fontSize: '12px', textTransform: 'uppercase', color: 'var(--color-slate)', marginBottom: '4px' }}>Your Answer:</p>
                    <p style={{ fontStyle: 'italic' }}>{evalItem.userAnswer}</p>
                  </div>
                  <p style={{ fontSize: '14.5px', marginBottom: '8px' }}>
                    <strong>Feedback:</strong> {evalItem.feedback}
                  </p>
                  <p style={{ fontSize: '14.5px', marginBottom: '12px' }}>
                    <strong>Improvements:</strong> {evalItem.improvements}
                  </p>
                  <details style={{ borderTop: '1px solid var(--color-bone)', paddingTop: '12px' }}>
                    <summary style={{ fontSize: '13px', cursor: 'pointer', fontWeight: 600, color: 'var(--color-slate)' }}>
                      Reference Guide & Ideal Concepts
                    </summary>
                    <p style={{ fontSize: '13.5px', marginTop: '8px', color: 'var(--color-slate)', whiteSpace: 'pre-line' }}>
                      {evalItem.correctAnswer}
                    </p>
                  </details>
                </div>
              ))}
            </div>
          </div>

          <div style={{ textAlign: 'center', marginTop: '32px', marginBottom: '48px' }}>
            <button className="btn btn-secondary" onClick={handleRestart} style={{ padding: '16px 32px' }}>
              Prepare Another JD
            </button>
          </div>
        </div>
      )}
    </div>
  );
}

export default App;
