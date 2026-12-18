import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { PlayCircle, Loader2 } from 'lucide-react';
import { toast } from '@/hooks/use-toast';
import { useMutation } from '@tanstack/react-query';
import { authApi } from '@/lib/apiClient';

interface StartAnalysisProps {
  onStart: (course: string, exercise: string, username: string, password: string, pairProgrammingEnabled: boolean) => void;
}

/**
 * Login form component for starting repository analysis.
 * Step 1: User enters Artemis credentials and exercise URL.
 * Step 2: User selects whether pair programming is part of the project.
 * Step 3: Triggers navigation to Teams page.
 */
const StartAnalysis = ({ onStart }: StartAnalysisProps) => {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [exerciseUrl, setExerciseUrl] = useState(() => {
    try {
      if (typeof window !== 'undefined' && window.localStorage) {
        return window.localStorage.getItem('harmonia.exerciseUrl') ?? '';
      }
    } catch {
      // Ignore errors
    }
    return '';
  });
  const [pairProgrammingMode, setPairProgrammingMode] = useState<'yes' | 'no'>(() => {
    try {
      if (typeof window !== 'undefined' && window.localStorage) {
        const stored = window.localStorage.getItem('harmonia.pairProgrammingMode');
        if (stored === 'yes' || stored === 'no') return stored;
      }
    } catch {
      // Ignore errors
    }
    return 'yes';
  });

  // Parse exercise URL to extract baseUrl, courseId, and exerciseId
  const parseExerciseUrl = (urlString: string) => {
    try {
      const url = new URL(urlString);
      const baseUrl = `${url.protocol}//${url.host}`;
      const path = url.pathname;
      const regex = /\/courses\/(\d+)\/exercises\/(\d+)/i;
      const match = path.match(regex);
      if (!match) return null;
      return { baseUrl, courseId: match[1], exerciseId: match[2] };
    } catch {
      return null;
    }
  };

  // Mutation for login
  const loginMutation = useMutation({
    mutationFn: async (params: { username: string; password: string; serverUrl: string; courseId: string }) => {
      try {
        return await authApi.login(params);
      } catch (error: unknown) {
        const axiosError = error as { response?: { status?: number } };
        const loginError = new Error('Login failed');
        (loginError as Error & { status?: number }).status = axiosError.response?.status;
        throw loginError;
      }
    },
  });

  const handleStart = async () => {
    const parsed = parseExerciseUrl(exerciseUrl.trim());
    if (!parsed) {
      toast({
        variant: 'destructive',
        title: 'Invalid URL',
        description: 'Please provide a valid Artemis exercise URL like https://.../courses/30/exercises/282',
      });
      return;
    }

    const { baseUrl, courseId, exerciseId } = parsed;

    try {
      // Step 1: Login
      await loginMutation.mutateAsync({
        username,
        password,
        serverUrl: baseUrl,
        courseId,
      });

      // Store server URL in localStorage for later usage
      try {
        if (typeof window !== 'undefined' && window.localStorage) {
          window.localStorage.setItem('harmonia.serverUrl', baseUrl);
        }
      } catch {
        // Ignore errors
      }

      // Step 2: Navigate to analysis
      onStart(courseId, exerciseId, username, password, pairProgrammingMode === 'yes');
    } catch (error) {
      const status = (error as Error & { status?: number }).status;
      if (status === 403) {
        toast({
          variant: 'destructive',
          title: 'Access denied',
          description: 'Your user is not listed as an instructor for the specified course.',
        });
      } else if (status === 502) {
        toast({
          variant: 'destructive',
          title: 'SSH key setup failed',
          description:
            'Harmonia could not register its SSH key in your Artemis account. Please try again or check your SSH keys in the Artemis settings.',
        });
      } else {
        toast({
          variant: 'destructive',
          title: 'Login failed',
          description: 'Please check your credentials and try again.',
        });
      }
    }
  };

  const isLoading = loginMutation.isPending;

  return (
    <div className="flex flex-col items-center justify-center min-h-screen gap-6 px-4">
      <div className="text-center space-y-4 max-w-2xl">
        <h1 className="text-4xl md:text-5xl font-bold bg-gradient-primary bg-clip-text">Welcome to Harmonia!</h1>
        <p className="text-lg text-muted-foreground">Analyze student team projects to assess collaboration quality</p>
      </div>

      <div className="w-full max-w-md space-y-4 mt-4">
        <div className="space-y-2">
          <Label htmlFor="exerciseUrl">Artemis Exercise URL</Label>
          <Input
            id="exerciseUrl"
            className="bg-white"
            placeholder="https://artemis.../courses/30/exercises/282"
            value={exerciseUrl}
            onChange={e => {
              setExerciseUrl(e.target.value);
              try {
                window.localStorage.setItem('harmonia.exerciseUrl', e.target.value);
              } catch {
                // Ignore errors
              }
            }}
            disabled={isLoading}
          />
        </div>

        <div className="space-y-2">
          <Label htmlFor="username">Artemis Username</Label>
          <Input
            id="username"
            className="bg-white"
            placeholder="Enter your username"
            value={username}
            onChange={e => setUsername(e.target.value)}
            disabled={isLoading}
          />
        </div>

        <div className="space-y-2">
          <Label htmlFor="password">Artemis Password</Label>
          <Input
            id="password"
            className="bg-white"
            type="password"
            placeholder="Enter your password"
            value={password}
            onChange={e => setPassword(e.target.value)}
            disabled={isLoading}
          />
        </div>

        <div className="space-y-2">
          <Label htmlFor="pair-programming-mode">Includes pair programming</Label>
          <Select
            value={pairProgrammingMode}
            onValueChange={value => {
              setPairProgrammingMode(value as 'yes' | 'no');
              try {
                window.localStorage.setItem('harmonia.pairProgrammingMode', value);
              } catch {
                // Ignore errors
              }
            }}
            disabled={isLoading}
          >
            <SelectTrigger id="pair-programming-mode" className="bg-white">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="yes">Yes</SelectItem>
              <SelectItem value="no">No</SelectItem>
            </SelectContent>
          </Select>
          <p className="text-sm text-muted-foreground">
            If enabled, you can upload the pair programming attendance document on the Teams page.
          </p>
        </div>

        <Button
          size="lg"
          onClick={handleStart}
          disabled={!exerciseUrl || !username || !password || isLoading}
          className="w-full mt-6 text-lg px-8 py-6 shadow-elevated hover:shadow-card transition-all"
        >
          {isLoading ? <Loader2 className="mr-2 h-5 w-5 animate-spin" /> : <PlayCircle className="mr-2 h-5 w-5" />}
          {loginMutation.isPending ? 'Logging in...' : 'Login'}
        </Button>
      </div>
    </div>
  );
};

export default StartAnalysis;
